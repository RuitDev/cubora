package com.mcserver.discordbot.game.chaos;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.hub.HubFigures;
import com.mcserver.discordbot.game.loadout.Loadouts;
import com.mcserver.discordbot.game.loadout.PlayerSaves;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.scene.GameMap;
import com.mcserver.discordbot.game.scene.Lobbies;
import com.mcserver.discordbot.game.scene.LobbyWorld;
import com.mcserver.discordbot.game.scene.SceneBuilder;
import com.mcserver.discordbot.game.scene.Stage;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Crystal Chaos: a platform in the sky with a hole in it, and under the hole an arena where everyone fights everyone
 * with the same crystal kit. Who is beaten is back in the arena at once, somewhere else. Blocks that were placed or blown up go back to how
 * they were after a while. Main thread only.
 */
public final class ChaosWorld extends LobbyWorld {

    private static final int Y = 64;
    /** Until what was changed is put back. */
    private static final long HEAL_MILLIS = 45_000;
    /** As long as a fight lasts after the last hit: who leaves the server in it is beaten. */
    private static final long FIGHT_MILLIS = 30_000;
    /** Falling in, nobody can be hurt; at the latest after this time they can. */
    private static final long SAFE_MILLIS = 6_000;
    private static final String KILLS = "chaos.kills";
    private static final String STREAK = "chaos.streak";

    /** Back in the arena, nobody can be hurt for this long, unless they hit first. */
    private static final long BACK_MILLIS = 2_500;
    private static final List<String> PRAISE = List.of("Boom!", "Down they go!", "Too easy!", "Nice one!", "What a hit!");

    private static final class Fighter {
        /** Stands on the ground already, so landing does not end the safe time. */
        boolean back;
        /** Until they have landed or this time has come. */
        long safeUntil = System.currentTimeMillis() + SAFE_MILLIS;
        int streak;
        UUID by;
        long hitAt;
    }

    /** Someone who set something off that explodes, and where. */
    private record Spark(Location at, UUID by, long when) { }

    private final Plugin plugin;
    private final PlayerSaves saves;
    private final Loadouts loadouts;
    private final Consumer<Player> kits;
    private final Consumer<Player> away;
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<Block, Long> changed = new LinkedHashMap<>();
    private final Map<UUID, UUID> crystals = new HashMap<>();
    private List<PlayerSaves.Best> top = List.of();
    private Spark anchor;
    private boolean spoiled;
    private int seconds;

    /** @param kits opens the editor for the kit @param away takes a player to the server's lobby */
    public ChaosWorld(Plugin plugin, Database db, SceneBuilder builder, PlayerSaves saves, Loadouts loadouts, Supplier<World> world, Predicate<Player> ready, Consumer<Player> kits, Consumer<Player> away) {
        super(world, ready, new Stage(plugin, db, builder, "chaos", Lobbies.CHAOS_VERSION, Lobbies::chaos, 0, Y, 0));
        this.plugin = plugin;
        this.saves = saves;
        this.loadouts = loadouts;
        this.kits = kits;
        this.away = away;
    }

    public int playing() {
        return fighters.size();
    }

    /** Hit a moment ago, so they can't go away now. */
    public boolean fighting(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        return f != null && System.currentTimeMillis() - f.hitAt < FIGHT_MILLIS && in(p);
    }

    @Override
    protected void opened(World w) {
        fighters.clear();
        changed.clear();
        crystals.clear();
        spoiled = false;
        w.setPVP(true);
        w.setDifficulty(org.bukkit.Difficulty.HARD);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.NATURAL_REGENERATION, true);
        readTop();
    }

    private void readTop() {
        saves.top(KILLS, false, 5, all -> top = all == null ? List.of() : all);
    }

    @Override
    protected List<Figure> figures() {
        return List.of();
    }

    @Override
    protected void extra(World w, List<HubFigures.Wanted> wanted) {
        StringBuilder text = new StringBuilder("§d§lCrystal Chaos\n§7").append(Msg.tr(null, "Jump into the hole and fight everyone")).append("\n§a").append(Msg.tr(null, playing() + " playing"));
        int n = 0;
        for (PlayerSaves.Best b : top) text.append("\n").append(++n == 1 ? "§6" : n == 2 ? "§f" : n == 3 ? "§c" : "§7").append(n).append(". ").append(b.name()).append(" §d").append(b.value());
        wanted.add(new HubFigures.Wanted("board", stage.at(w, new GameMap.Spot(0.5, Lobbies.CHAOS_TOP + 3.2, 0.5, 0)), null, text.toString()));
    }

    @Override
    protected List<Tool> tools(Player p) {
        return List.of(new Tool(0, Material.END_CRYSTAL, "Drop in", "Or jump into the hole", v -> drop(v)),
                new Tool(4, Material.CHEST, "Your kit", "Sort the items and the hotbar as you like", kits),
                new Tool(8, Material.RED_BED, "To the lobby", "Leave Crystal Chaos", away));
    }

    @Override
    protected boolean carries(Player p) {
        return !fighters.containsKey(p.getUniqueId());
    }

    @Override
    protected boolean safe(Player p) {
        return super.safe(p) && !fighters.containsKey(p.getUniqueId());
    }

    @Override
    protected boolean rescues(Player p) {
        return !fighters.containsKey(p.getUniqueId());
    }

    // ---- in and out

    private Location hole(World w) {
        return stage.at(w, new GameMap.Spot(0.5 + (Math.random() - 0.5) * 3, Lobbies.CHAOS_TOP - 1, 0.5 + (Math.random() - 0.5) * 3, (float) (Math.random() * 360)));
    }

    /** Through the hole, also right after being beaten. */
    private void drop(Player p) {
        if (!stage.stands()) {
            Msg.info(p, "The arena is still being built. Try again in a moment.");
            return;
        }
        begin(p);
        p.setFallDistance(0);
        p.teleport(hole(p.getWorld()));
    }

    private void begin(Player p) {
        Fighter f = fighters.computeIfAbsent(p.getUniqueId(), u -> new Fighter());
        f.safeUntil = System.currentTimeMillis() + SAFE_MILLIS;
        f.back = false;
        f.by = null;
        f.hitAt = 0;
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        KeptState.clear(p);
        restock(p);
    }

    private void restock(Player p) {
        p.getInventory().clear();
        ChaosKit.give(p);
        loadouts.arrange(p, ChaosKit.ID);
        AttributeInstance max = p.getAttribute(ServerCompat.maxHealth());
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(10);
        p.setFireTicks(0);
    }

    @Override
    protected void look(Player p) {
        Fighter f = fighters.get(p.getUniqueId());
        Location at = p.getLocation();
        double up = at.getY() - Y;
        if (f == null) {
            if (up > Lobbies.CHAOS_TOP - 1.5) return;
            // In the shaft: they jumped. Anywhere else they came back to the server in the middle of the arena.
            if (stage.stands() && Math.hypot(at.getX() - 0.5, at.getZ() - 0.5) < 5 && up > Lobbies.CHAOS_CEILING - 4) begin(p);
            else if (up < Lobbies.CHAOS_CEILING) p.teleport(spawn(p.getWorld()));
            return;
        }
        if (up < Lobbies.CHAOS_BOTTOM - 4) lost(p, null); // below everything
        if (f.safeUntil > 0 && !f.back && ((Entity) p).isOnGround() && up < Lobbies.CHAOS_CEILING) {
            f.safeUntil = 0;
            p.setFallDistance(0);
        }
        // The hole is only a way down.
        if (up > Lobbies.CHAOS_CEILING - 0.5 && p.getVelocity().getY() > 0) {
            p.setGliding(false);
            p.setVelocity(new Vector(0, -0.8, 0));
            if (up > Lobbies.CHAOS_TOP - 1) p.teleport(stage.at(p.getWorld(), new GameMap.Spot(0.5, Lobbies.CHAOS_CEILING - 3, 0.5, at.getYaw())));
        }
        if (p.getTicksLived() % 40 == 0 && f.streak > 1) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§d§l" + f.streak + " §7" + Msg.tr(p, "in a row")));
    }

    private static boolean landing(Fighter f) {
        return f.safeUntil > System.currentTimeMillis();
    }

    private Player hitter(Fighter f, Player victim) {
        Player by = f.by == null || System.currentTimeMillis() - f.hitAt > FIGHT_MILLIS ? null : Bukkit.getPlayer(f.by);
        return by == victim ? null : by;
    }

    /** Somewhere on the ground of the arena, as far from the others as a few tries find; the hole when there is none. */
    private Location ground(Player p) {
        World w = p.getWorld();
        Location best = null;
        double most = -1;
        for (int i = 0; i < 14; i++) {
            double a = Math.random() * Math.PI * 2;
            double far = 6 + Math.random() * (Lobbies.CHAOS_RADIUS - 14);
            Location at = floor(w, stage.x + (int) Math.round(Math.cos(a) * far), stage.z + (int) Math.round(Math.sin(a) * far));
            if (at == null) continue;
            double near = 10_000;
            for (UUID u : fighters.keySet()) {
                Player o = u.equals(p.getUniqueId()) ? null : Bukkit.getPlayer(u);
                if (o != null && o.getWorld() == w) near = Math.min(near, o.getLocation().distanceSquared(at));
            }
            if (near <= most) continue;
            most = near;
            best = at;
        }
        if (best == null) return hole(w);
        best.setYaw((float) Math.toDegrees(Math.atan2(best.getX() - stage.x, stage.z - best.getZ()))); // towards the middle
        return best;
    }

    /** The ground at this place, below the roof and any tree; null where there is none to stand on. */
    private Location floor(World w, int x, int z) {
        for (int y = Y + 20; y > Y + Lobbies.CHAOS_BOTTOM; y--) {
            Block b = w.getBlockAt(x, y, z);
            if (!b.getType().isSolid() || b.getType() == Material.BARRIER || org.bukkit.Tag.LEAVES.isTagged(b.getType())) continue;
            return b.getRelative(0, 1, 0).isPassable() && !b.getRelative(0, 1, 0).isLiquid() && b.getRelative(0, 2, 0).isPassable() ? b.getLocation().add(0.5, 1, 0.5) : null;
        }
        return null;
    }

    /** Beaten: whoever hit them last gets the kill, and they are back in the arena, somewhere else. */
    private void lost(Player p, Player by) {
        Fighter f = fighters.get(p.getUniqueId());
        if (f == null) return;
        Player winner = by != null && by != p ? by : hitter(f, p);
        won(p, winner);
        f.streak = 0;
        p.getWorld().strikeLightningEffect(p.getLocation());
        p.closeInventory();
        // The way back comes a tick later, not inside the event that beat them.
        begin(p);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!here(p) || !fighters.containsKey(p.getUniqueId())) return;
            p.setFallDistance(0);
            p.setVelocity(new Vector());
            Fighter again = fighters.get(p.getUniqueId());
            again.back = true;
            again.safeUntil = System.currentTimeMillis() + BACK_MILLIS;
            p.teleport(ground(p));
            title(p, "§c" + Msg.tr(p, "You were beaten"), winner == null ? "" : "§7" + Msg.tr(p, "by " + winner.getName()));
        });
    }

    private void won(Player loser, Player winner) {
        Fighter f = winner == null ? null : fighters.get(winner.getUniqueId());
        String line = winner == null ? loser.getName() + " is out." : winner.getName() + " beat " + loser.getName() + ".";
        for (Player o : loser.getWorld().getPlayers()) Msg.info(o, line);
        if (f == null) return;
        f.streak++;
        restock(winner);
        title(winner, "§d" + Msg.tr(winner, praise(f.streak)), "§7" + Msg.tr(winner, "You beat " + loser.getName()));
        winner.playSound(winner.getLocation(), "minecraft:entity.player.levelup", 1f, 1.4f);
        saves.count(KILLS, winner.getUniqueId(), winner.getName(), 1);
        saves.record(STREAK, winner.getUniqueId(), winner.getName(), f.streak, false, before -> { });
        if (f.streak % 5 == 0) for (Player o : loser.getWorld().getPlayers()) Msg.ok(o, winner.getName() + " has beaten " + f.streak + " in a row!");
    }

    private static String praise(int streak) {
        return switch (streak) {
            case 1 -> PRAISE.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(PRAISE.size()));
            case 2 -> "Two in a row!";
            case 3 -> "Three in a row!";
            case 4 -> "Unstoppable!";
            default -> "Legendary!";
        };
    }

    private static void title(Player p, String big, String small) {
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(s.deserialize(big), s.deserialize(small), Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
    }

    // ---- hits

    private Player culprit(EntityDamageEvent e, Player victim) {
        if (e instanceof EntityDamageByEntityEvent hit) {
            Entity by = hit.getDamager();
            if (by instanceof Player p) return p;
            if (by instanceof Projectile shot && shot.getShooter() instanceof Player p) return p;
            UUID who = crystals.get(by.getUniqueId());
            return who == null ? null : Bukkit.getPlayer(who);
        }
        boolean blast = e.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION;
        return blast && anchor != null && System.currentTimeMillis() - anchor.when < 500 && anchor.at.getWorld() == victim.getWorld() && anchor.at.distanceSquared(victim.getLocation()) < 200 ? Bukkit.getPlayer(anchor.by) : null;
    }

    /** Runs late and also for cancelled events: in here only the game decides. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHurt(EntityDamageEvent e) {
        if (!in0(e.getEntity())) return;
        if (e.getEntity() instanceof EnderCrystal && e instanceof EntityDamageByEntityEvent hit) {
            Player by = hit.getDamager() instanceof Player p ? p : hit.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
            UUID chain = crystals.get(hit.getDamager().getUniqueId());
            if (by != null && !fighters.containsKey(by.getUniqueId())) e.setCancelled(true);
            else if (by != null) crystals.put(e.getEntity().getUniqueId(), by.getUniqueId());
            else if (chain != null) crystals.put(e.getEntity().getUniqueId(), chain);
            return;
        }
        if (!(e.getEntity() instanceof Player victim)) return;
        Fighter f = fighters.get(victim.getUniqueId());
        if (f == null) return;
        Player by = culprit(e, victim);
        if (landing(f) || by != null && !fighters.containsKey(by.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (by != null) {
            e.setCancelled(false);
            Fighter theirs = fighters.get(by.getUniqueId());
            theirs.safeUntil = 0;
            if (by != victim) {
                f.by = by.getUniqueId();
                f.hitAt = System.currentTimeMillis();
                theirs.hitAt = f.hitAt;
                if (theirs.by == null) theirs.by = victim.getUniqueId();
            }
        }
        if (e.isCancelled() || e.getFinalDamage() < victim.getHealth() || totem(victim, e.getCause())) return;
        e.setCancelled(true);
        lost(victim, by);
    }

    private boolean in0(Entity e) {
        return e.getWorld() == world();
    }

    private static boolean totem(Player p, EntityDamageEvent.DamageCause by) {
        return by != EntityDamageEvent.DamageCause.VOID && !by.name().equals("KILL")
                && (p.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING || p.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING);
    }

    /** Something killed them without going through damage. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        if (!fighters.containsKey(e.getEntity().getUniqueId()) || !in(e.getEntity())) return;
        e.setCancelled(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        lost(e.getEntity(), null);
    }

    /** Who leaves the server in a fight has lost it. */
    @EventHandler(priority = EventPriority.LOW)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Fighter f = fighters.get(p.getUniqueId());
        if (f != null && in(p)) {
            Player by = hitter(f, p);
            if (by != null) won(p, by);
        }
        fighters.remove(p.getUniqueId());
    }

    /** Not to the platform, and not out of the arena. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPearl(PlayerTeleportEvent e) {
        if (e.getTo() == null || !in(e.getPlayer()) || !fighters.containsKey(e.getPlayer().getUniqueId())) return;
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && !e.getCause().name().contains("CHORUS")) return;
        Location to = e.getTo();
        if (to.getWorld() != world() || to.getY() > Y + Lobbies.CHAOS_CEILING - 1 || Math.hypot(to.getX(), to.getZ()) > Lobbies.CHAOS_RADIUS) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onHungry(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && in(p) && e.getFoodLevel() < 18) e.setFoodLevel(18); // sprinting never ends, eating still works
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onToss(PlayerDropItemEvent e) {
        if (in(e.getPlayer()) && fighters.containsKey(e.getPlayer().getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPick(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && in(p) && fighters.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    // ---- blocks

    private boolean arena(Location at) {
        return stage.map() != null && stage.map().open.test(at.getBlockX() - stage.x, at.getBlockY() - stage.y, at.getBlockZ() - stage.z);
    }

    @Override
    protected boolean mayBuild(Player p, Location at) {
        return staff(p) || fighters.containsKey(p.getUniqueId()) && arena(at);
    }

    @Override
    protected boolean explosionsBreak(Location at) {
        return arena(at);
    }

    @Override
    protected String refusal(Player p, Location at) {
        return "Only in the arena.";
    }

    private void change(Block b) {
        if (!in1(b)) return;
        changed.remove(b);
        changed.put(b, System.currentTimeMillis() + HEAL_MILLIS);
        if (spoiled) return;
        spoiled = true;
        stage.spoil();
    }

    private boolean in1(Block b) {
        return b.getWorld() == world() && arena(b.getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void placed(BlockPlaceEvent e) {
        if (fighters.containsKey(e.getPlayer().getUniqueId())) change(e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void broken(BlockBreakEvent e) {
        if (!fighters.containsKey(e.getPlayer().getUniqueId()) || !in1(e.getBlock())) return;
        e.setDropItems(false);
        change(e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void blownUp(EntityExplodeEvent e) {
        if (e.getLocation().getWorld() != world()) return;
        e.setYield(0);
        e.blockList().forEach(this::change);
        crystals.remove(e.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void blownUp(BlockExplodeEvent e) {
        if (e.getBlock().getWorld() != world()) return;
        e.setYield(0);
        change(e.getBlock());
        e.blockList().forEach(this::change);
    }

    /** An anchor is about to go off, or its lamp is lit. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void anchors(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || b == null || b.getType() != Material.RESPAWN_ANCHOR || b.getWorld() != world()) return;
        ItemStack held = e.getItem();
        change(b);
        if (held == null || held.getType() != Material.GLOWSTONE) anchor = new Spark(b.getLocation(), e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @Override
    protected void second(World w) {
        fighters.keySet().removeIf(u -> Bukkit.getPlayer(u) == null || Bukkit.getPlayer(u).getWorld() != w);
        if (++seconds % 15 == 0) readTop();
        boolean empty = fighters.isEmpty();
        if (empty && !changed.isEmpty() || seconds % 60 == 0) {
            for (Entity e : w.getEntities()) if (e instanceof Item || (e instanceof EnderCrystal || e instanceof Projectile) && (empty || e.getTicksLived() > 1200)) e.remove();
            crystals.keySet().removeIf(u -> Bukkit.getEntity(u) == null);
        }
        heal(w, empty);
    }

    /** Puts back what is due, or all of it when nobody is there. */
    private void heal(World w, boolean all) {
        long now = System.currentTimeMillis();
        int n = 0;
        for (Iterator<Map.Entry<Block, Long>> it = changed.entrySet().iterator(); it.hasNext() && n < 3000; ) {
            Map.Entry<Block, Long> e = it.next();
            if (!all && e.getValue() > now) break; // the oldest come first
            Block b = e.getKey();
            String was = stage.map().blocks.at(b.getX() - stage.x, b.getY() - stage.y, b.getZ() - stage.z);
            // Nobody is buried: it waits until they have gone.
            if (was != null && !all && !w.getNearbyEntities(org.bukkit.util.BoundingBox.of(b).expand(0.1), x -> x instanceof Player).isEmpty()) continue;
            b.setBlockData(was == null ? Material.AIR.createBlockData() : stage.block(was), false);
            it.remove();
            n++;
        }
        if (!changed.isEmpty() || !spoiled) return;
        spoiled = false;
        stage.whole();
    }
}
