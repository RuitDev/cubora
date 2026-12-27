package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * The endless parkour: every player gets a course of their own. The next blocks appear as they land and the ones behind
 * them vanish. It can run in several places at once, each with an object of this class: in the air above a start plate,
 * where whoever falls is back at the start with their number, or on a {@link Lane}, where they are back on their island
 * and a new course begins at once. A course on a lane can have a goal; then it has checkpoints, and a fall leads back to
 * the last one. Who runs, and the records, are the same for all places. Main thread.
 */
public final class EndlessParkour implements Listener {

    /** Blocks that are there before the player needs them, and kept behind them. */
    private static final int AHEAD = 2;
    private static final int BEHIND = 1;
    private static final int TOP = 10;
    /** Jumps between two checkpoints of a course with a goal. */
    public static final int CHECKPOINT = 10;
    private static final Material CHECK = Material.EMERALD_BLOCK;
    private static final Material GOAL = Material.GOLD_BLOCK;
    private static final Set<String> HELPS = Set.of("speed", "jump_boost", "slow_falling", "levitation");
    private static final List<List<Material>> LOOKS = List.of(
            List.of(Material.LIGHT_BLUE_CONCRETE, Material.BLUE_CONCRETE, Material.CYAN_CONCRETE, Material.PURPLE_CONCRETE),
            List.of(Material.LIME_CONCRETE, Material.YELLOW_CONCRETE, Material.ORANGE_CONCRETE, Material.RED_CONCRETE, Material.MAGENTA_CONCRETE),
            List.of(Material.CHERRY_PLANKS, Material.PINK_TERRACOTTA, Material.PINK_CONCRETE, Material.WHITE_CONCRETE),
            List.of(Material.AMETHYST_BLOCK, Material.PURPUR_BLOCK, Material.OBSIDIAN, Material.CRYING_OBSIDIAN),
            List.of(Material.PRISMARINE, Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE, Material.SEA_LANTERN),
            List.of(Material.COPPER_BLOCK, Material.CUT_COPPER, Material.QUARTZ_BLOCK, Material.POLISHED_DEEPSLATE));

    /**
     * A place for one player.
     *
     * @param edge the block of their island the first jump starts from; the course goes on from there to higher z
     * @param home where they stand on the island
     */
    public record Lane(Location home, JumpCourse.Cell edge) { }

    /** What a player reached. {@code goal} is 0 on an endless course. */
    public record Progress(int jumps, int goal) { }

    private static final class Run {
        final EndlessParkour owner;
        final Player player;
        final World world;
        final JumpCourse course;
        final List<Material> look;
        /** Oldest first. The player is on {@code on}; what comes after it is ahead. */
        final Deque<JumpCourse.Cell> blocks = new ArrayDeque<>();
        /** The last blocks of a course with a goal, also those that are gone. */
        final Deque<JumpCourse.Cell> near = new ArrayDeque<>();
        JumpCourse.Cell on;
        int jumps;
        int best;
        boolean told;
        /** Null above a start plate. */
        Lane lane;
        int goal;
        /** Blocks placed so far. */
        int placed;
        /** The last checkpoint, or null for the island. */
        JumpCourse.Cell check;
        int checked;
        long since;
        boolean race;

        Run(EndlessParkour owner, Player player, World world, JumpCourse course, List<Material> look) {
            this.owner = owner;
            this.player = player;
            this.world = world;
            this.course = course;
            this.look = look;
        }
    }

    private final Plugin plugin;
    private final Database db;
    private final HubStore store;
    private final SettingsService settings;
    private final Supplier<Location> start;
    private final Random random = new Random();
    /** Of every place, so that nobody runs twice and everyone else can ask in one place. */
    private static final Map<UUID, Run> RUNS = new HashMap<>();
    private static List<HubStore.Best> top = List.of();
    private BiConsumer<Player, Long> finished = (p, millis) -> { };

    /** True while they are jumping, wherever that is: nothing should move them then. */
    public boolean running(UUID player) {
        return RUNS.containsKey(player);
    }

    public static int running() {
        return RUNS.size();
    }

    /** Null while the player is on no course. */
    public static Progress progress(UUID player) {
        Run r = RUNS.get(player);
        return r == null ? null : new Progress(r.jumps, r.goal);
    }

    /** @param then hears who reached a goal and after how many milliseconds */
    public void onFinish(BiConsumer<Player, Long> then) {
        finished = then;
    }
    private boolean moving;

    /** @param start the start plate, or null when there is none */
    public EndlessParkour(Plugin plugin, Database db, HubStore store, SettingsService settings, Supplier<Location> start) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.settings = settings;
        this.start = start;
    }

    /** While the module starts: reads the records and removes blocks a crash left behind. */
    public void load() {
        top = store.top(TOP);
        clearLeftovers();
    }

    /** Only worlds that are loaded; a block that is something else by now was changed by somebody and stays. */
    void clearLeftovers() {
        for (World w : Bukkit.getWorlds()) {
            for (JumpCourse.Cell c : store.standing(w.getName())) {
                if (RUNS.values().stream().anyMatch(r -> r.world == w && r.blocks.contains(c))) continue; // somebody jumps there
                Block b = w.getBlockAt(c.x(), c.y(), c.z());
                if (b.getType() == CHECK || b.getType() == GOAL || LOOKS.stream().anyMatch(l -> l.contains(b.getType()))) b.setType(Material.AIR, false);
                store.standing(w.getName(), c, false);
            }
        }
    }

    public List<HubStore.Best> top() {
        return top;
    }

    boolean runs(Player p) {
        return RUNS.containsKey(p.getUniqueId());
    }

    /** Begins a run. Answers why not, or null. */
    String start(Player p) {
        Location plate = start.get();
        if (!settings.getBoolean("hub.parkour") || plate == null) return "The endless parkour is closed right now.";
        if (runs(p)) return "You are already on the parkour.";
        String helped = helped(p);
        if (helped != null) return helped;
        JumpCourse course = new JumpCourse(new JumpCourse.Cell(plate.getBlockX(), plate.getBlockY(), plate.getBlockZ()), random);
        Run r = new Run(this, p, plate.getWorld(), course, LOOKS.get(random.nextInt(LOOKS.size())));
        JumpCourse.Cell first = course.first(c -> free(r, c));
        if (first == null) return "The parkour is full right now. Try again in a moment.";
        RUNS.put(p.getUniqueId(), r);
        r.on = first;
        place(r, first);
        for (int i = 0; i < AHEAD; i++) grow(r);
        Location at = new Location(r.world, first.x() + 0.5, first.y() + 1, first.z() + 0.5);
        JumpCourse.Cell next = r.blocks.stream().skip(1).findFirst().orElse(first);
        at.setDirection(new org.bukkit.util.Vector(next.x() - first.x(), next.y() - first.y() - 0.8, next.z() - first.z()));
        if (!move(p, at)) {
            end(r, false);
            return "You can't start the parkour right now.";
        }
        Msg.info(p, "Jump from block to block. New ones appear by themselves. How far can you get?");
        readBest(r);
        return null;
    }

    private void readBest(Run r) {
        Tasks.db(plugin, db, () -> store.best(r.player.getUniqueId()), best -> {
            if (best != null) r.best = best;
        });
    }

    // ---- lanes

    /** The field in front of a lane's edge: the course stays in there, a little above and below the island. */
    static JumpCourse.Cell middle(JumpCourse.Cell edge) {
        return new JumpCourse.Cell(edge.x(), edge.y() - (JumpCourse.LOW + JumpCourse.HIGH) / 2, edge.z() + JumpCourse.RADIUS + 1);
    }

    /**
     * Begins a course on a lane; one that is running there ends. The player is brought to the island.
     *
     * @param goal jumps to the finish, or 0 for an endless course
     * @param seed the same seed makes the same course on every lane
     * @param race the time counts from now, not from the first jump
     * @return why not, or null
     */
    public String start(Player p, Lane lane, int goal, long seed, boolean race) {
        String helped = helped(p);
        if (helped != null) return helped;
        Run before = RUNS.get(p.getUniqueId());
        if (before != null) before.owner.end(before, false);
        if (!move(p, lane.home())) return "You can't start the parkour right now.";
        begin(p, lane, goal, seed, race, before == null || before.lane == null ? -1 : before.best);
        return null;
    }

    private void begin(Player p, Lane lane, int goal, long seed, boolean race, int best) {
        Run r = new Run(this, p, lane.home().getWorld(), new JumpCourse(middle(lane.edge()), new Random(seed)), LOOKS.get(random.nextInt(LOOKS.size())));
        r.lane = lane;
        r.goal = goal;
        r.race = race;
        r.on = lane.edge();
        r.since = System.currentTimeMillis();
        RUNS.put(p.getUniqueId(), r);
        for (int i = 0; i < AHEAD; i++) grow(r);
        if (best >= 0) r.best = best;
        else readBest(r);
    }

    /** After a fall: to the last checkpoint, or to the island with a new course. */
    private void fell(Run r) {
        if (r.lane == null) {
            end(r, true);
            return;
        }
        r.player.playSound(r.player.getLocation(), "minecraft:block.note_block.bass", 1f, 0.8f);
        if (r.goal == 0) {
            end(r, true);
            begin(r.player, r.lane, 0, random.nextLong(), false, Math.max(r.best, r.jumps));
            return;
        }
        Location to = r.lane.home().clone();
        if (r.check != null) {
            to = new Location(r.world, r.check.x() + 0.5, r.check.y() + 1, r.check.z() + 0.5);
            List<JumpCourse.Cell> all = new ArrayList<>(r.blocks);
            int next = all.indexOf(r.check) + 1;
            if (next < all.size()) to.setDirection(new org.bukkit.util.Vector(all.get(next).x() - r.check.x(), all.get(next).y() - r.check.y() - 0.8, all.get(next).z() - r.check.z()));
        }
        r.on = r.check == null ? r.lane.edge() : r.check;
        r.jumps = r.checked;
        move(r.player, to);
    }

    /** What would make it too easy, or null. */
    private static String helped(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || p.isFlying() || p.isGliding()) return "The parkour is only for players who can't fly right now.";
        if (p.isInsideVehicle()) return "Get off first.";
        if (p.getWalkSpeed() > 0.21f) return "You are too fast for the parkour right now.";
        for (PotionEffect e : p.getActivePotionEffects()) if (HELPS.contains(e.getType().getKey().getKey())) return "Wait until your potion effects are over.";
        return null;
    }

    private boolean move(Player p, Location to) {
        moving = true;
        try {
            p.setFallDistance(0);
            return p.teleport(to);
        } finally {
            moving = false;
        }
    }

    // ---- blocks

    /** Air with room to stand and jump, and away from everyone's blocks. */
    private boolean free(Run mine, JumpCourse.Cell c) {
        if (c.y() < mine.world.getMinHeight() || c.y() + 4 >= mine.world.getMaxHeight()) return false;
        for (Run r : RUNS.values()) {
            if (r.world != mine.world || mine.lane != null && r != mine) continue; // every lane has its own field
            for (JumpCourse.Cell b : r.blocks) {
                if (r == mine && b.equals(last(r))) continue;
                if (Math.max(Math.abs(b.x() - c.x()), Math.abs(b.z() - c.z())) <= (r == mine ? 1 : 4) && Math.abs(b.y() - c.y()) <= 5) return false;
            }
        }
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) for (int y = 0; y <= 4; y++) if (!mine.world.getBlockAt(c.x() + x, c.y() + y, c.z() + z).getType().isAir()
                    && !mine.blocks.contains(new JumpCourse.Cell(c.x() + x, c.y() + y, c.z() + z))) return false;
        }
        return true;
    }

    /** Not beside, above or below the last blocks. Only those count, because more may still stand on one lane than on another. */
    private static boolean apart(Run r, JumpCourse.Cell c) {
        return r.near.stream().limit(Math.max(0, r.near.size() - 1)).noneMatch(b -> Math.max(Math.abs(b.x() - c.x()), Math.abs(b.z() - c.z())) <= 1 && Math.abs(b.y() - c.y()) <= 5);
    }

    private static JumpCourse.Cell last(Run r) {
        return r.blocks.isEmpty() ? r.on : r.blocks.peekLast();
    }

    private void place(Run r, JumpCourse.Cell c) {
        r.blocks.addLast(c);
        r.placed++;
        r.near.addLast(c);
        if (r.near.size() > 2 * CHECKPOINT + AHEAD) r.near.removeFirst();
        Material what = r.goal > 0 && r.placed == r.goal ? GOAL : r.goal > 0 && r.placed % CHECKPOINT == 0 ? CHECK : r.look.get(random.nextInt(r.look.size()));
        r.world.getBlockAt(c.x(), c.y(), c.z()).setType(what, false);
        r.world.spawnParticle(Particle.END_ROD, c.x() + 0.5, c.y() + 0.5, c.z() + 0.5, 6, 0.4, 0.4, 0.4, 0.01);
        String world = r.world.getName();
        db.async(() -> store.standing(world, c, true));
    }

    private void remove(Run r, JumpCourse.Cell c) {
        r.world.getBlockAt(c.x(), c.y(), c.z()).setType(Material.AIR, false);
        String world = r.world.getName();
        db.async(() -> store.standing(world, c, false));
    }

    private void grow(Run r) {
        if (r.goal > 0 && r.placed >= r.goal) return;
        // By the number of the block, not by where the player is, so that two courses with one seed are the same.
        JumpCourse.Cell next = r.course.next(last(r), r.goal > 0 ? r.placed : r.jumps, r.goal > 0 ? c -> apart(r, c) : c -> free(r, c));
        if (next != null) place(r, next);
    }

    // ---- the run

    /** Every tick. */
    public void tick() {
        for (Run r : List.copyOf(RUNS.values())) {
            if (r.owner != this) continue;
            Player p = r.player;
            String helped = helped(p);
            if (helped != null) {
                Msg.err(p, helped);
                end(r, r.lane == null);
                continue;
            }
            Location at = p.getLocation();
            if (!at.getWorld().equals(r.world)) {
                end(r, false);
                continue;
            }
            int lowest = r.on.y();
            boolean ahead = !r.blocks.contains(r.on);
            for (JumpCourse.Cell c : r.blocks) {
                if (ahead) lowest = Math.min(lowest, c.y());
                else ahead = c.equals(r.on);
            }
            if (at.getY() < lowest - 0.6 || Math.hypot(at.getX() - r.on.x(), at.getZ() - r.on.z()) > 14) {
                fell(r);
                continue;
            }
            land(r, at);
        }
    }

    private static boolean standsOn(Player p, Location at, JumpCourse.Cell c) {
        double up = at.getY() - c.y() - 1;
        // Half a block and half a player: feet still hold on beyond the edge.
        return Math.abs(at.getX() - c.x() - 0.5) < 0.81 && Math.abs(at.getZ() - c.z() - 0.5) < 0.81 && up > -0.01 && (up < 0.01 || up < 0.2 && ((org.bukkit.entity.Entity) p).isOnGround());
    }

    private void land(Run r, Location at) {
        List<JumpCourse.Cell> all = new ArrayList<>(r.blocks);
        int now = all.indexOf(r.on);
        for (int i = all.size() - 1; i > now; i--) {
            if (!standsOn(r.player, at, all.get(i))) continue;
            if (r.jumps == 0 && !r.race) r.since = System.currentTimeMillis();
            r.jumps += i - now;
            r.on = all.get(i);
            int keep = i - BEHIND;
            if (r.goal > 0) {
                int first = r.placed - all.size() + 1; // the number of the oldest block that stands
                int check = (first + i) / CHECKPOINT * CHECKPOINT;
                if (check > r.checked && check >= first) {
                    r.checked = check;
                    r.check = all.get(check - first);
                    r.player.playSound(r.player.getLocation(), "minecraft:entity.experience_orb.pickup", 1f, 1f);
                }
                keep = r.checked == 0 ? 0 : r.checked - first;
            }
            for (int old = 0; old < keep; old++) {
                remove(r, all.get(old));
                r.blocks.removeFirst();
            }
            for (int n = all.size() - 1 - i; n < AHEAD; n++) grow(r);
            if (r.goal > 0 && r.jumps >= r.goal) {
                long millis = System.currentTimeMillis() - r.since;
                end(r, false);
                finished.accept(r.player, millis);
                return;
            }
            landed(r);
            return;
        }
        // Someone's block was in the way when it should have grown.
        if (now == all.size() - 1) grow(r);
    }

    private void landed(Run r) {
        Player p = r.player;
        p.playSound(p.getLocation(), "minecraft:block.note_block.pling", 0.7f, (float) Math.pow(2, (r.jumps % 25 - 12) / 12.0));
        if (r.goal > 0) {
            if (!r.race) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§b§l" + r.jumps + " §7/ " + r.goal));
            return;
        }
        p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§b§l" + r.jumps + (r.best > 0 ? "  §7" + Msg.tr(p, "Best: " + Math.max(r.best, r.jumps)) : "")));
        if (r.best > 0 && r.jumps > r.best && !r.told) {
            r.told = true;
            p.playSound(p.getLocation(), "minecraft:entity.player.levelup", 1f, 1.2f);
            Msg.ok(p, "You beat your own best! Keep going.");
        }
    }

    /** {@code back}: takes the player to the start. */
    private void end(Run r, boolean back) {
        if (!RUNS.remove(r.player.getUniqueId(), r)) return;
        for (JumpCourse.Cell c : r.blocks) remove(r, c);
        if (back && r.lane != null) move(r.player, r.lane.home());
        Location plate = r.lane != null ? null : start.get();
        if (back && plate != null) {
            Location to = plate.clone().add(0.5, 0, 3.5);
            to.setYaw(180);
            to.setPitch(0);
            move(r.player, to);
        }
        if (r.jumps == 0 || r.goal > 0) return;
        Player p = r.player;
        p.playSound(p.getLocation(), "minecraft:block.note_block.bass", 1f, 0.8f);
        // Whoever starts again at once would have the chat full of these.
        if (r.lane != null && (r.jumps <= r.best || r.best == 0)) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§f"
                + Msg.tr(p, "You made " + r.jumps + (r.jumps == 1 ? " jump." : " jumps.")) + (r.best > 0 ? " §7" + Msg.tr(p, "Best: " + r.best) : "")));
        else Msg.ok(p, "You made " + r.jumps + (r.jumps == 1 ? " jump." : " jumps.") + (r.jumps > r.best && r.best > 0 ? " That is your new best!" : r.best > 0 ? " Your best is " + r.best + "." : ""));
        int record = top.isEmpty() ? 0 : top.get(0).jumps();
        int jumps = r.jumps;
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            store.ran(p.getUniqueId(), p.getName(), jumps, now);
            return store.top(TOP);
        }, best -> {
            if (best != null) top = best;
        });
        if (record > 0 && jumps > record && settings.getBoolean("hub.parkour-announce")) {
            for (Player other : r.world.getPlayers()) Msg.info(other, p.getName() + " set a new parkour record: " + jumps + " jumps!");
        }
    }

    /** Ends a run where the player is. */
    public void leave(Player p, boolean back) {
        Run r = RUNS.get(p.getUniqueId());
        if (r != null && r.owner == this) end(r, back);
    }

    public void stop() {
        for (Run r : List.copyOf(RUNS.values())) if (r.owner == this) end(r, true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!moving) leave(e.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        leave(e.getPlayer(), true);
    }
}
