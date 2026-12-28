package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import com.mcserver.discordbot.game.hub.JumpCourse;
import com.mcserver.discordbot.game.scene.GameMap.Box;
import com.mcserver.discordbot.game.scene.GameMap.Spot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The ready-made parkour courses: a path that winds up around something worth looking at, with a checkpoint every
 * {@value #CHECKPOINT} jumps and a gold platform at the end. Every jump is within reach of a normal sprint jump. Pure.
 */
public enum CoursePlan {
    CHERRY("Cherry Tree", Look.BLOSSOM, 40, 3.0, 5, "pink_wool", "stripped_cherry_log", "cherry_planks", "white_wool"),
    TEMPLE("Sea Temple", Look.DESERT, 50, 3.4, 9, "prismarine_bricks", "dark_prismarine", "prismarine", "cyan_terracotta"),
    SPIRE("Frozen Spire", Look.FROST, 60, 3.8, 21, "light_blue_wool", "white_concrete", "spruce_planks", "calcite"),
    TOWER("Ember Tower", Look.EMBER, 70, 4.3, 35, "red_nether_bricks", "polished_blackstone", "orange_terracotta", "nether_bricks");

    public static final int CHECKPOINT = 10;
    /** Raise it when a course changes, so that servers build it again and the best times start over. */
    public static final int VERSION = 1;
    private static final double NEAR = 10.5;
    private static final double FAR = 16;

    public final String label;
    public final Look look;
    public final int jumps;
    /** The widest jump here. */
    private final double most;
    private final int seed;
    private final String[] steps;

    CoursePlan(String label, Look look, int jumps, double most, int seed, String... steps) {
        this.label = label;
        this.look = look;
        this.jumps = jumps;
        this.most = most;
        this.seed = seed;
        this.steps = steps;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean checkpoint(int step) {
        return step > 0 && step < jumps && step % CHECKPOINT == 0;
    }

    public GameMap draw() {
        List<int[]> path = path();
        int top = path.get(path.size() - 1)[1];
        Scene s = new Scene(look, 34, -20, top + 22, seed);
        s.island(Scene.round(29), (x, z) -> Math.max(0, Math.hypot(x, z) - 19) * 0.4 * HubCanvas.hills(x / 6 + 5, z / 6 + 5) * 2, 16);
        s.grow(Scene.round(29), 20 / 29.0, 0.88);
        switch (this) {
            case CHERRY -> cherry(s, top);
            case TEMPLE -> temple(s, top);
            case SPIRE -> spire(s, top);
            case TOWER -> tower(s, top);
        }
        clear(s.c, path);
        for (int i = 1; i < path.size(); i++) {
            int[] at = path.get(i);
            boolean finish = i == jumps;
            if (finish || checkpoint(i)) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) s.c.set(at[0] + dx, at[1], at[2] + dz, finish ? "gold_block" : dx == 0 && dz == 0 ? "sea_lantern" : "lime_concrete");
            } else {
                s.c.set(at[0], at[1], at[2], steps[(i / CHECKPOINT + (s.chance(i, 77, seed) < 0.3 ? 1 : 0)) % steps.length]);
            }
        }
        // Where it begins.
        int[] first = path.get(0);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (Math.hypot(dx, dz) < 2.5) s.c.set(first[0] + dx, 0, first[2] + dz, Math.hypot(dx, dz) < 1 ? "sea_lantern" : look.brick);
        s.c.join();
        GameMap m = new GameMap(s.c);
        m.path.addAll(path);
        int[] second = path.get(1);
        m.spawns.add(new Spot(first[0] + 0.5, 1, first[2] + 0.5, GameMap.yaw(first[0], first[2], second[0], second[2])));
        m.box = new Box(-36, -6, -36, 36, top + 20, 36);
        return m;
    }

    /** The steps from the ground to the finish, each {x, y, z} of the block to stand on. */
    public List<int[]> path() {
        for (int tries = 0; ; tries++) {
            List<int[]> out = tryPath(new Random(seed * 1000L + tries));
            if (out != null) return out;
            if (tries > 5000) throw new IllegalStateException("No path for " + this); // the seeds in use are tried by a test
        }
    }

    private List<int[]> tryPath(Random random) {
        List<int[]> out = new ArrayList<>();
        out.add(new int[] {(int) Math.round((NEAR + FAR) / 2), 0, 0});
        while (out.size() <= jumps) {
            int[] from = out.get(out.size() - 1);
            int[] next = null;
            int n = out.size();
            boolean wide = checkpoint(n) || n == jumps;
            boolean fromWide = checkpoint(n - 1);
            for (int i = 0; i < 60 && next == null; i++) {
                int up = random.nextInt(100) < 58 ? 1 : random.nextInt(100) < 80 ? 0 : -1;
                if (from[1] + up < 1) up = 1;
                double far = Math.min(most, JumpCourse.reach(up)) - random.nextDouble() * 1.1;
                if (wide || fromWide) far += 1; // a platform is a block bigger on every side
                double angle = Math.atan2(from[2], from[0]) + far / Math.hypot(from[0], from[2]);
                double r = Math.max(NEAR, Math.min(FAR, Math.hypot(from[0], from[2]) + (random.nextDouble() - 0.5) * 4));
                int x = (int) Math.round(Math.cos(angle) * r);
                int z = (int) Math.round(Math.sin(angle) * r);
                double d = gap(from, x, z, fromWide, wide);
                if (d > Math.min(most, JumpCourse.reach(up)) || d < 1.9) continue;
                int y = from[1] + up;
                if (free(out, x, y, z, wide)) next = new int[] {x, y, z};
            }
            if (next == null) return null;
            out.add(next);
        }
        return out;
    }

    /** How far apart two steps are for a jump, from the blocks of a platform that are nearest to each other. */
    static double gap(int[] from, int x, int z, boolean fromWide, boolean wide) {
        int room = (fromWide ? 1 : 0) + (wide ? 1 : 0);
        return Math.hypot(Math.max(0, Math.abs(x - from[0]) - room), Math.max(0, Math.abs(z - from[2]) - room));
    }

    /** Nobody bumps their head on the round above, and no step can be reached from one that is not before it. */
    private static boolean free(List<int[]> path, int x, int y, int z, boolean wide) {
        for (int i = 0; i < path.size() - 1; i++) {
            int[] p = path.get(i);
            int apart = Math.max(Math.abs(p[0] - x), Math.abs(p[2] - z));
            if (apart <= (wide ? 4 : 3) && Math.abs(p[1] - y) < 6) return false;
        }
        return true;
    }

    /** Takes away what grew into the way. */
    private void clear(HubCanvas c, List<int[]> path) {
        for (int i = 1; i < path.size(); i++) {
            int[] a = path.get(i - 1);
            int[] b = path.get(i);
            int wide = checkpoint(i) || i == jumps ? 2 : 1;
            for (int t = 0; t <= 8; t++) {
                int x = (int) Math.round(a[0] + (b[0] - a[0]) * t / 8.0);
                int z = (int) Math.round(a[2] + (b[2] - a[2]) * t / 8.0);
                int y = Math.min(a[1], b[1]);
                for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) for (int h = Math.max(1, y); h <= y + 5; h++) c.set(x + dx, h, z + dz, null);
            }
        }
    }

    // ---- what the path winds around; it keeps inside a radius of 9 below the end of the path

    private static void cherry(Scene s, int top) {
        String wood = "cherry_wood";
        s.nature().limb(0, 0, 0, 1.5, top * 0.45, -1, 4.2, 2.8, wood);
        s.nature().limb(1.5, top * 0.45, -1, -0.5, top + 6, 1, 2.8, 1.6, wood);
        for (int i = 0; i < 7; i++) {
            double a = i * Math.PI * 2 / 7;
            s.nature().limb(Math.cos(a) * 3, 4, Math.sin(a) * 3, Math.cos(a) * 8.5, 0, Math.sin(a) * 8.5, 1.5, 0.6, wood);
            double far = 13 + i % 3 * 2;
            double y = top + 9 + i % 2 * 3;
            s.nature().limb(-0.5, top + 3, 1, Math.cos(a) * far, y, Math.sin(a) * far, 1.3, 0.4, wood);
            s.nature().crown(Math.cos(a) * far, y + 2, Math.sin(a) * far, 7.5, 4, "cherry");
            // Small tufts on the trunk, below the great crown.
            double h = 8 + i * (top - 10) / 7.0;
            s.nature().crown(Math.cos(a * 3) * 5, h, Math.sin(a * 3) * 5, 3, 1.8, "cherry");
        }
        s.nature().crown(0, top + 14, 0, 13, 6, "cherry");
    }

    private static void temple(Scene s, int top) {
        s.disc(0, 9.4, "dark_prismarine");
        s.ring(1, 7.6, 8.8, "prismarine_bricks");
        s.disc(1, 7.6, "water");
        for (int y = 1; y <= top + 5; y++) {
            boolean band = y % 9 == 0 || y == top + 5;
            s.disc(y, band ? 5.4 : 3.4, band ? "dark_prismarine" : y % 9 == 5 ? "sea_lantern" : "prismarine_bricks");
            for (int i = 0; i < 4 && !band; i++) {
                double a = Math.PI / 4 + i * Math.PI / 2;
                s.c.set((int) Math.round(Math.cos(a) * 5), y, (int) Math.round(Math.sin(a) * 5), "prismarine");
            }
        }
        for (int h = 0; h <= 7; h++) s.disc(top + 6 + h, 6.4 - h * 0.85, h % 2 == 0 ? "prismarine_bricks" : "dark_prismarine");
        s.c.set(0, top + 14, 0, "sea_lantern");
    }

    private static void spire(Scene s, int top) {
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            double far = i == 0 ? 0 : 4.2;
            double tall = i == 0 ? top + 14 : (top + 4) * (0.35 + s.chance(i, 50, 0) * 0.5);
            for (int y = 0; y <= tall; y++) {
                double r = (i == 0 ? 5.4 : 3.2) * Math.pow(1 - y / (tall + 1), 0.55);
                double cx = Math.cos(a) * far;
                double cz = Math.sin(a) * far;
                for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
                    if (Math.hypot(x - cx, z - cz) > r) continue;
                    double c = s.chance(x, y, z);
                    s.c.set(x, y, z, c < 0.5 ? "packed_ice" : c < 0.85 ? "blue_ice" : c < 0.9 ? "sea_lantern" : "snow_block");
                }
            }
        }
    }

    private static void tower(Scene s, int top) {
        for (int y = 1; y <= top + 9; y++) {
            boolean band = y % 12 == 0 || y > top + 6;
            double r = band ? 7.2 : 5.6 - Math.min(1, y / 40.0);
            for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                double far = Math.hypot(x, z);
                if (far > r) continue;
                boolean window = !band && y % 12 > 3 && y % 12 < 8 && (Math.abs(x) < 1 || Math.abs(z) < 1) && far > r - 1.4;
                double c = s.chance(x, y, z);
                if (y > top + 7 && ((x + z) & 1) == 0) continue;
                if (y > top + 7 && far < r - 1.2) continue;
                s.c.set(x, y, z, window ? "shroomlight" : band ? "polished_blackstone_bricks" : c < 0.08 ? "gilded_blackstone" : c < 0.35 ? "cracked_polished_blackstone_bricks" : c < 0.5 ? "blackstone" : "polished_blackstone_bricks");
            }
        }
        s.disc(top + 8, 2.6, "magma_block");
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + 0.2;
            s.nature().limb(Math.cos(a) * 5, 5, Math.sin(a) * 5, Math.cos(a) * 8.6, 0, Math.sin(a) * 8.6, 1.2, 0.8, "blackstone");
        }
    }
}
