package com.mcserver.discordbot.game.parkour;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.loadout.PlayerSaves;
import com.mcserver.discordbot.game.scene.CoursePlan;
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
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The world of the ready-made parkour courses: a meadow to choose on, and four courses around it in sight. Falling
 * takes a player back to their last checkpoint; the time runs from the first jump to the gold block. Main thread only.
 */
public final class CourseWorld extends LobbyWorld {

    private static final int Y = 64;
    private static final int Z = 2000;
    private static final int AWAY = 130;
    private static final int BOARD = 3;

    private static final class Run {
        final CoursePlan plan;
        /** The furthest step stood on, and the last checkpoint. */
        int step;
        int checkpoint;
        /** 0 until they leave the start. */
        long since;
        boolean done;

        Run(CoursePlan plan) {
            this.plan = plan;
        }
    }

    private final Plugin plugin;
    private final PlayerSaves saves;
    private final BooleanSupplier endless;
    private final Consumer<Player> goEndless;
    private final Consumer<Player> goRandom;
    private final Consumer<Player> away;
    private final Map<CoursePlan, Stage> courses = new EnumMap<>(CoursePlan.class);
    private final Map<CoursePlan, List<PlayerSaves.Best>> best = new EnumMap<>(CoursePlan.class);
    private final Map<UUID, Run> runs = new HashMap<>();

    /**
     * @param endless   whether there is an endless parkour to go to
     * @param goEndless takes a player there
     * @param goRandom  the same, to a course with a finish that nobody has seen before
     * @param away      takes a player to the server's lobby
     */
    public CourseWorld(Plugin plugin, Database db, SceneBuilder builder, PlayerSaves saves, Supplier<World> world, Predicate<Player> ready, BooleanSupplier endless, Consumer<Player> goEndless,
                       Consumer<Player> goRandom, Consumer<Player> away) {
        super(world, ready, new Stage(plugin, db, builder, "parkour", Lobbies.VERSION, Lobbies::parkour, 0, Y, Z));
        this.plugin = plugin;
        this.saves = saves;
        this.endless = endless;
        this.goEndless = goEndless;
        this.goRandom = goRandom;
        this.away = away;
        for (CoursePlan p : CoursePlan.values()) {
            double angle = Math.toRadians(-150 + p.ordinal() * 40);
            courses.put(p, new Stage(plugin, db, builder, "course." + p.id(), CoursePlan.VERSION, p::draw, (int) Math.round(Math.cos(angle) * AWAY), Y - 8, Z + (int) Math.round(Math.sin(angle) * AWAY)));
        }
    }

    private static String key(CoursePlan p) {
        return "parkour." + p.id() + "." + CoursePlan.VERSION;
    }

    private void readBest(CoursePlan p) {
        saves.top(key(p), true, BOARD, all -> best.put(p, all == null ? List.of() : all));
    }

    @Override
    protected void opened(World w) {
        runs.clear();
        for (Stage s : courses.values()) s.in(w);
        for (CoursePlan p : CoursePlan.values()) readBest(p);
    }

    static String time(long millis) {
        return millis >= 60_000 ? String.format(Locale.ROOT, "%d:%05.2f", millis / 60_000, millis % 60_000 / 1000.0) : String.format(Locale.ROOT, "%.2f", millis / 1000.0);
    }

    private static Figure figure(CoursePlan p, String text, Consumer<Player> click) {
        return switch (p) {
            case CHERRY -> new Figure("bee", 2.2, text, click);
            case TEMPLE -> new Figure("drowned", 1.1, text, click);
            case SPIRE -> new Figure("snow_golem", 1.3, text, click);
            case TOWER -> new Figure("wither_skeleton", 1.1, text, click);
        };
    }

    @Override
    protected List<Figure> figures() {
        List<Figure> out = new ArrayList<>();
        out.add(null);
        String[] hard = {"§aEasy", "§eMedium", "§6Hard", "§cVery hard"};
        for (CoursePlan p : CoursePlan.values()) {
            StringBuilder text = new StringBuilder("§f§l" + Msg.tr(null, p.label) + "\n" + hard[p.ordinal()].substring(0, 2) + Msg.tr(null, hard[p.ordinal()].substring(2)) + "§7, " + Msg.tr(null, p.jumps + " jumps"));
            int n = 0;
            for (PlayerSaves.Best b : best.getOrDefault(p, List.of())) text.append("\n").append(++n == 1 ? "§6" : n == 2 ? "§f" : "§c").append(b.name()).append(" §b").append(time(b.value()));
            out.add(figure(p, text.toString(), v -> start(v, p)));
        }
        if (endless.getAsBoolean()) {
            out.set(0, new Figure("frog", 2, "§b§l" + Msg.tr(null, "Endless Parkour") + "\n§7" + Msg.tr(null, "The way never ends"), goEndless));
            out.add(new Figure("rabbit", 2, "§d§l" + Msg.tr(null, "New course") + "\n§7" + Msg.tr(null, "A different one every time, with a finish"), goRandom));
        }
        return out;
    }

    // ---- a run

    /** On a course right now. */
    public boolean running(Player p) {
        return in(p) && runs.containsKey(p.getUniqueId());
    }

    public int playing() {
        return runs.size();
    }

    private void start(Player p, CoursePlan plan) {
        Stage s = courses.get(plan);
        if (!s.stands()) {
            Msg.info(p, "This course is still being built. Try again in a moment.");
            return;
        }
        runs.put(p.getUniqueId(), new Run(plan));
        move(p, back(p.getWorld(), plan, 0));
        title(p, "§b§l" + Msg.tr(p, plan.label), "§7" + Msg.tr(p, "Reach the gold block at the top"), 40);
    }

    private static void move(Player p, Location to) {
        p.setFallDistance(0);
        p.setVelocity(new org.bukkit.util.Vector());
        p.teleport(to);
    }

    /** On a checkpoint, looking at the next step. */
    private Location back(World w, CoursePlan plan, int checkpoint) {
        Stage s = courses.get(plan);
        List<int[]> path = s.map().path;
        int[] at = path.get(checkpoint);
        int[] to = path.get(checkpoint + 1);
        Location out = new Location(w, s.x + at[0] + 0.5, s.y + at[1] + 1, s.z + at[2] + 0.5);
        return out.setDirection(new org.bukkit.util.Vector(to[0] - at[0], 0, to[2] - at[2]));
    }

    @Override
    protected void look(Player p) {
        Run r = runs.get(p.getUniqueId());
        if (r == null) {
            if (stage.map() != null && !stage.covers(p.getLocation()) && p.getGameMode() == GameMode.ADVENTURE) move(p, spawn(p.getWorld()));
            return;
        }
        Stage s = courses.get(r.plan);
        List<int[]> path = s.map().path;
        Location at = p.getLocation();
        if (r.done) return;
        if (at.getY() < s.y + path.get(r.checkpoint)[1] - 3 || !s.covers(at)) {
            r.step = r.checkpoint;
            move(p, back(p.getWorld(), r.plan, r.checkpoint));
            p.playSound(p.getLocation(), "minecraft:entity.enderman.teleport", 0.5f, 1.2f);
            return;
        }
        if (((Entity) p).isOnGround()) stand(p, r, path, at.getX() - s.x, at.getY() - s.y, at.getZ() - s.z);
        if (r.since > 0 && p.getTicksLived() % 4 == 0) {
            p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§b§l" + r.step + " §7/ " + r.plan.jumps + "   §f" + time(System.currentTimeMillis() - r.since)));
        }
    }

    private void stand(Player p, Run r, List<int[]> path, double x, double y, double z) {
        int[] start = path.get(0);
        if (r.checkpoint == 0 && y < 1.5) {
            // On the ground: the clock starts when they leave the start, and again when they come back to it.
            if (Math.hypot(x - start[0] - 0.5, z - start[2] - 0.5) < 2.4) {
                r.since = 0;
                r.step = 0;
            }
            return;
        }
        for (int i = Math.min(path.size() - 1, r.step + 3); i > r.step; i--) {
            int[] b = path.get(i);
            double wide = r.plan.checkpoint(i) || i == r.plan.jumps ? 1.85 : 0.85;
            if (Math.abs(x - b[0] - 0.5) > wide || Math.abs(z - b[2] - 0.5) > wide || Math.abs(y - b[1] - 1) > 0.2) continue;
            if (r.since == 0) r.since = System.currentTimeMillis();
            for (int c = r.step + 1; c <= i; c++) {
                if (!r.plan.checkpoint(c)) continue;
                r.checkpoint = c;
                p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§a" + Msg.tr(p, "Checkpoint")));
                p.playSound(p.getLocation(), "minecraft:entity.experience_orb.pickup", 1f, 1f);
            }
            r.step = i;
            if (i == r.plan.jumps) finished(p, r);
            return;
        }
    }

    private void finished(Player p, Run r) {
        r.done = true;
        long took = System.currentTimeMillis() - r.since;
        title(p, "§6§l" + time(took), "§7" + Msg.tr(p, r.plan.label), 60);
        p.playSound(p.getLocation(), "minecraft:ui.toast.challenge_complete", 1f, 1f);
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 60, 0.6, 1, 0.6, 0.1);
        CoursePlan plan = r.plan;
        saves.record(key(plan), p.getUniqueId(), p.getName(), took, true, before -> {
            readBest(plan);
            if (!p.isOnline()) return;
            if (before == null) Msg.ok(p, "You made " + plan.label + " in " + time(took) + ".");
            else if (took < before) Msg.ok(p, "A new best on " + plan.label + ": " + time(took) + ", " + time(before - took) + " faster.");
            else Msg.info(p, plan.label + ": " + time(took) + ". Your best is " + time(before) + ".");
        });
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (runs.get(p.getUniqueId()) == r) runs.remove(p.getUniqueId());
            if (here(p) && !runs.containsKey(p.getUniqueId())) move(p, spawn(p.getWorld()));
        }, 80);
    }

    private static void title(Player p, String big, String small, int ticks) {
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(s.deserialize(big), s.deserialize(small), Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(ticks * 50L), Duration.ofMillis(300))));
    }

    @Override
    protected boolean rescues(Player p) {
        return !runs.containsKey(p.getUniqueId());
    }

    @Override
    protected void second(World w) {
        runs.keySet().removeIf(u -> Bukkit.getPlayer(u) == null || Bukkit.getPlayer(u).getWorld() != w);
    }

    @Override
    protected List<Tool> tools(Player p) {
        Run r = runs.get(p.getUniqueId());
        if (r == null) return List.of(new Tool(8, Material.RED_BED, "To the lobby", "Leave the parkour", away));
        return List.of(new Tool(3, Material.LIME_DYE, "Last checkpoint", "Go back to it", v -> {
            Run now = runs.get(v.getUniqueId());
            if (now == null || now.done) return;
            now.step = now.checkpoint;
            move(v, back(v.getWorld(), now.plan, now.checkpoint));
        }), new Tool(4, Material.SLIME_BALL, "Restart", "From the ground, with a new time", v -> {
            Run now = runs.get(v.getUniqueId());
            if (now != null && !now.done) start(v, now.plan);
        }), new Tool(8, Material.OAK_DOOR, "Other courses", "Back to the meadow", v -> {
            runs.remove(v.getUniqueId());
            move(v, spawn(v.getWorld()));
        }));
    }
}
