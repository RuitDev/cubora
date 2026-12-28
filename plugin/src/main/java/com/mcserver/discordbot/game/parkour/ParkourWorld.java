package com.mcserver.discordbot.game.parkour;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.hub.EndlessParkour;
import com.mcserver.discordbot.game.hub.HubFigures;
import com.mcserver.discordbot.game.hub.HubStore;
import com.mcserver.discordbot.game.hub.JumpCourse;
import com.mcserver.discordbot.game.mode.LandGuard;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The world of the endless parkour ({@code /worlds create endless}). Everyone gets an island of their own with a course in
 * front of it, run by {@link EndlessParkour}: an endless one, or one with a finish for a race, which is the same for
 * both players. There is no hunger and no damage, and nobody changes a block. Always on, idle while there is no such
 * world. Main thread only.
 */
public final class ParkourWorld extends LandGuard {

    private static final NamespacedKey ITEM = new NamespacedKey("cubora", "parkour_item");
    private static final int DEFAULT_GOAL = 30;
    private static final int COUNTDOWN = 3;
    private static final int BOARD_LINES = 5;

    private static final class Race {
        final List<UUID> players;
        final List<String> names;
        /** Seconds until the start; below 0 they are running. */
        int wait = COUNTDOWN;
        final long seed = ThreadLocalRandom.current().nextLong();

        Race(Player a, Player b) {
            players = List.of(a.getUniqueId(), b.getUniqueId());
            names = List.of(a.getName(), b.getName());
        }
    }

    private final EndlessParkour engine;
    private final Supplier<World> world;
    /** The player has the items of this world and is in no match. */
    private final Predicate<Player> ready;
    private final Consumer<Player> enter;
    private final Consumer<Player> away;
    private final IntSupplier jumps;
    private final HubFigures boards = new HubFigures();
    private final Map<UUID, Integer> lanes = new HashMap<>();
    private final List<Race> races = new ArrayList<>();
    /** Who wants a course with a finish when they arrive. */
    private final java.util.Set<UUID> finish = new java.util.HashSet<>();
    private World known;
    private int ticks;

    /**
     * @param world the open parkour world, or null
     * @param enter brings a player there
     * @param away  takes a player to the lobby, or to another world where there is none
     * @param jumps jumps to the finish of a race
     */
    public ParkourWorld(EndlessParkour engine, Supplier<World> world, Predicate<Player> ready, Consumer<Player> enter, Consumer<Player> away, IntSupplier jumps) {
        this.engine = engine;
        this.world = world;
        this.ready = ready;
        this.enter = enter;
        this.away = away;
        this.jumps = jumps;
        engine.onFinish(this::finished);
    }

    /** Whether there is a parkour world to go to. */
    public boolean open() {
        return world.get() != null;
    }

    public boolean in(Player p) {
        World w = world.get();
        return w != null && p.getWorld() == w;
    }

    public void enter(Player p) {
        enter.accept(p);
    }

    /** Brings them there onto a course with a finish. */
    public void enterCourse(Player p) {
        finish.add(p.getUniqueId());
        enter.accept(p);
    }

    // ---- islands

    /** Where a player arrives: their own island, which is made now if it is not there. With null, the first one. */
    public Location spawn(World w, Player p) {
        int lane = 0;
        if (p != null) {
            while (lanes.containsValue(lane)) lane++;
            Integer mine = lanes.putIfAbsent(p.getUniqueId(), lane);
            if (mine != null) lane = mine;
        }
        build(w, lane);
        return home(w, lane);
    }

    private static Location home(World w, int lane) {
        return new Location(w, ParkourIsland.x(lane) + 0.5, ParkourIsland.Y + 1, 0.5, 0, 5);
    }

    private static void build(World w, int lane) {
        int x = ParkourIsland.x(lane);
        ParkourIsland.blocks().forEach((at, what) -> {
            Block b = w.getBlockAt(x + at.x(), ParkourIsland.Y + at.y(), at.z());
            Material m = Material.valueOf(what);
            if (b.getType() == m) return;
            org.bukkit.block.data.BlockData data = m.createBlockData();
            if (data instanceof org.bukkit.block.data.type.Leaves leaves) leaves.setPersistent(true);
            b.setBlockData(data, false);
        });
    }

    private EndlessParkour.Lane lane(Player p) {
        World w = p.getWorld();
        Location home = spawn(w, p);
        return new EndlessParkour.Lane(home, new JumpCourse.Cell(home.getBlockX(), ParkourIsland.Y, ParkourIsland.RADIUS));
    }

    // ---- every tick

    public void tick() {
        World w = world.get();
        if (w != known) {
            known = w;
            lanes.clear();
            races.clear();
            boards.clear();
            if (w != null) prepare(w);
        }
        if (w == null) return;
        engine.tick();
        if (++ticks % 5 != 0) return;
        for (Player p : w.getPlayers()) {
            if (!ready.test(p) || p.isDead()) continue;
            if (p.getGameMode() == GameMode.SURVIVAL) p.setGameMode(GameMode.ADVENTURE);
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue; // staff looking around
            items(p);
            if (engine.running(p.getUniqueId())) continue;
            if (race(p.getUniqueId()) == null) begin(p);
            else if (p.getLocation().getY() < ParkourIsland.Y - 2) p.teleport(lane(p).home()); // jumped off before the start
        }
        if (ticks % 20 == 0) second(w);
        races.removeIf(this::over);
    }

    private void prepare(World w) {
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setSpawnLocation(home(w, 0));
        // The ground first, and not by waiting for it: other worlds may be growing right now.
        List<java.util.concurrent.CompletableFuture<?>> ground = new ArrayList<>();
        int x = ParkourIsland.x(0), r = ParkourIsland.RADIUS + 2;
        for (int cx = x - r >> 4; cx <= x + r >> 4; cx++) for (int cz = -r >> 4; cz <= r >> 4; cz++) ground.add(w.getChunkAtAsync(cx, cz));
        java.util.concurrent.CompletableFuture.allOf(ground.toArray(java.util.concurrent.CompletableFuture[]::new)).thenRun(() -> {
            if (known == w) build(w, 0);
        });
        engine.load();
    }

    /** The endless course, from their island. */
    private void begin(Player p) {
        if (finish.remove(p.getUniqueId())) {
            practise(p);
            return;
        }
        String no = engine.start(p, lane(p), 0, ThreadLocalRandom.current().nextLong(), false);
        if (no != null) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§c" + Msg.tr(p, no)));
    }

    private void second(World w) {
        lanes.keySet().removeIf(u -> Bukkit.getPlayer(u) == null || Bukkit.getPlayer(u).getWorld() != w && race(u) == null);
        List<HubFigures.Wanted> wanted = new ArrayList<>();
        String text = board();
        for (int lane : lanes.values()) wanted.add(new HubFigures.Wanted("board" + lane, home(w, lane).add(4.5, 2.2, 5), null, text));
        boards.show(wanted);
        for (Race r : races) {
            if (r.wait < 0) continue;
            List<Player> both = players(r);
            if (both.size() < 2) continue; // it is over, which the next look finds
            if (r.wait > 0) {
                for (Player p : both) {
                    title(p, "§e" + r.wait, "", 20);
                    p.playSound(p.getLocation(), "minecraft:block.note_block.hat", 1f, 1f);
                }
            } else {
                for (Player p : both) {
                    String no = engine.start(p, lane(p), goal(), r.seed, true);
                    if (no != null) Msg.err(p, no);
                    title(p, "§aGo!", "", 20);
                    p.playSound(p.getLocation(), "minecraft:block.note_block.pling", 1f, 2f);
                }
            }
            r.wait--;
        }
    }

    private String board() {
        StringBuilder out = new StringBuilder("§b§l" + Msg.tr(null, "Best jumpers"));
        int n = 0;
        for (HubStore.Best b : engine.top()) {
            if (++n > BOARD_LINES) break;
            out.append("\n").append(n == 1 ? "§6" : n == 2 ? "§f" : n == 3 ? "§c" : "§7").append(n).append(". ").append(b.name()).append(" §b").append(b.jumps());
        }
        if (n == 0) out.append("\n§7").append(Msg.tr(null, "Nobody has jumped yet."));
        return out.toString();
    }

    // ---- races

    private int goal() {
        int n = jumps.getAsInt();
        return n < 1 ? DEFAULT_GOAL : n;
    }

    private Race race(UUID player) {
        for (Race r : races) if (r.players.contains(player)) return r;
        return null;
    }

    private static List<Player> players(Race r) {
        return r.players.stream().map(Bukkit::getPlayer).filter(java.util.Objects::nonNull).toList();
    }

    /** Both have to be here. Null when it begins, or the reason why not. */
    String race(Player a, Player b) {
        for (Player p : List.of(a, b)) {
            if (race(p.getUniqueId()) != null) return p.getName() + " is in a race already.";
            if (!in(p) || !ready.test(p)) return p.getName() + " is not on the parkour.";
        }
        for (Player p : List.of(a, b)) {
            engine.leave(p, false);
            p.teleport(lane(p).home());
            Msg.info(p, "The same course for both of you. The first one at the gold block wins: " + goal() + " jumps, a checkpoint every " + EndlessParkour.CHECKPOINT + ".");
        }
        races.add(new Race(a, b));
        return null;
    }

    /** Somebody went away. Otherwise shows how far both are. */
    private boolean over(Race r) {
        for (int i = 0; i < 2; i++) {
            Player p = Bukkit.getPlayer(r.players.get(i));
            if (p != null && in(p) && (r.wait >= 0 || engine.running(p.getUniqueId()))) continue;
            Player other = Bukkit.getPlayer(r.players.get(1 - i));
            if (other != null) Msg.ok(other, r.names.get(i) + " left the race, so you win.");
            return true;
        }
        if (r.wait >= 0) return false;
        for (int i = 0; i < 2; i++) {
            EndlessParkour.Progress mine = EndlessParkour.progress(r.players.get(i));
            EndlessParkour.Progress theirs = EndlessParkour.progress(r.players.get(1 - i));
            if (mine != null && theirs != null) {
                Bukkit.getPlayer(r.players.get(i)).sendActionBar(LegacyComponentSerializer.legacySection().deserialize(
                        "§b§l" + mine.jumps() + " §7/ " + mine.goal() + "   §7" + r.names.get(1 - i) + " §f" + theirs.jumps()));
            }
        }
        return false;
    }

    private void finished(Player p, long millis) {
        String time = String.format(java.util.Locale.ROOT, "%.2f", millis / 1000.0);
        Race r = race(p.getUniqueId());
        races.remove(r);
        if (r == null) {
            title(p, "§6" + Msg.tr(p, "Finish!"), "§f" + Msg.tr(p, time + " seconds"), 50);
            Msg.ok(p, "You made the course in " + time + " seconds.");
        } else {
            for (Player one : players(r)) {
                title(one, one == p ? "§6" + Msg.tr(one, "You win!") : "§e" + Msg.tr(one, p.getName() + " wins"), "§f" + Msg.tr(one, time + " seconds"), 50);
                Msg.ok(one, p.getName() + " wins the race in " + time + " seconds.");
            }
        }
        p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1f, 1.2f);
        // Everyone goes on with the endless course.
        for (Player one : r == null ? List.of(p) : players(r)) if (in(one)) begin(one);
    }

    private static void title(Player p, String big, String small, int ticks) {
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(s.deserialize(big), s.deserialize(small), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(ticks * 50L), Duration.ofMillis(300))));
    }

    /** Whom to race, or the course with a finish alone. */
    void ask(Player p) {
        Dialogs.Screen screen = Dialogs.screen("Race a friend").text("Both get the same course with a finish. Who falls goes on from the last checkpoint.");
        int n = 0;
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other == p || !p.canSee(other)) continue;
            n++;
            String name = other.getName();
            screen.player(name, name, "Sends an invitation.", v -> v.performCommand("parkour invite " + name));
        }
        if (n == 0) screen.text("Nobody else is online right now.");
        screen.button("Practise alone", "The course with a finish, against the clock.", Material.CLOCK, this::practise).open(p);
    }

    private void practise(Player p) {
        if (!in(p) || !ready.test(p) || race(p.getUniqueId()) != null) return;
        String no = engine.start(p, lane(p), goal(), ThreadLocalRandom.current().nextLong(), false);
        if (no != null) Msg.err(p, no);
        else Msg.info(p, "Reach the gold block: " + goal() + " jumps, a checkpoint every " + EndlessParkour.CHECKPOINT + ". The time starts with your first jump.");
    }

    // ---- items

    private enum Tool {
        RESTART(3, Material.SLIME_BALL, "§a§l", "Restart", "A new course from the start"),
        RACE(4, Material.PLAYER_HEAD, "§b§l", "Race a friend", "The same course for both of you"),
        LEAVE(8, Material.RED_BED, "§c§l", "To the lobby", "Leave the parkour");

        final int slot;
        final Material icon;
        final String colour;
        final String label;
        final String about;

        Tool(int slot, Material icon, String colour, String label, String about) {
            this.slot = slot;
            this.icon = icon;
            this.colour = colour;
            this.label = label;
            this.about = about;
        }
    }

    private static String tool(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
    }

    /** The three items and nothing else. */
    private static void items(Player p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack there = inv.getItem(i);
            Tool wanted = null;
            for (Tool t : Tool.values()) if (t.slot == i) wanted = t;
            if (wanted == null ? there == null : wanted.name().equals(tool(there))) continue;
            if (wanted == null) {
                inv.setItem(i, null);
                continue;
            }
            ItemStack item = Items.make(wanted.icon, 1, wanted.colour + Msg.tr(p, wanted.label), List.of("§7" + Msg.tr(p, wanted.about)));
            ItemMeta meta = item.getItemMeta();
            meta.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, wanted.name());
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        String tool = in(p) ? tool(e.getItem()) : null;
        if (tool == null || !e.getAction().isRightClick()) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND || !ready.test(p) || p.hasCooldown(e.getItem().getType())) return;
        p.setCooldown(e.getItem().getType(), 10);
        switch (Tool.valueOf(tool)) {
            case RESTART -> {
                Race r = race(p.getUniqueId());
                if (r != null) Msg.err(p, "Not during a race. Who falls goes on from the last checkpoint.");
                else begin(p);
            }
            case RACE -> ask(p);
            case LEAVE -> away.accept(p);
        }
    }

    // ---- nothing happens to anybody here

    private void stop(Cancellable e, org.bukkit.entity.Entity who) {
        if (who instanceof Player p && in(p) && p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDamage(EntityDamageEvent e) {
        if (!e.getCause().name().equals("KILL")) stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onHunger(FoodLevelChangeEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (e.getClickedInventory() == e.getWhoClicked().getInventory() || tool(e.getCurrentItem()) != null || tool(e.getCursor()) != null) stop(e, e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (tool(e.getOldCursor()) != null) stop(e, e.getWhoClicked());
    }

    /** After the engine's own listener. */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lanes.remove(e.getPlayer().getUniqueId());
        finish.remove(e.getPlayer().getUniqueId());
    }

    @Override
    protected boolean covers(World w) {
        return w == world.get();
    }

    @Override
    protected Object region(World w, int x, int z) {
        return "parkour";
    }

    @Override
    protected boolean mayBuild(Player player, Location at) {
        return player.getGameMode() == GameMode.CREATIVE && player.hasPermission("cubora.worlds.admin");
    }

    @Override
    protected boolean mayUse(Player player, Location at) {
        return mayBuild(player, at);
    }

    @Override
    protected String refusal(Player player, Location at) {
        return "Nothing can be changed here.";
    }
}
