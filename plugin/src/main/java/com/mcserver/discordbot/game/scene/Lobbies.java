package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import com.mcserver.discordbot.game.scene.GameMap.Box;
import com.mcserver.discordbot.game.scene.GameMap.Spot;

import java.util.function.DoubleBinaryOperator;

/** The places players arrive at: the lobby of the duels, the start of the parkour, and the arena of Crystal Chaos. Pure. */
public final class Lobbies {

    /** Raise it when one of them changes, so that servers build it again. */
    public static final int VERSION = 1;

    private Lobbies() { }

    // ---- duels

    /** A round square under cherry trees with room for sixteen figures in front of whoever arrives. */
    public static GameMap duels() {
        int r = 24;
        Scene s = new Scene(Look.BLOSSOM, r + 24, -24, 40, 11);
        DoubleBinaryOperator in = Scene.round(r + 19);
        s.island(in, (x, z) -> Math.max(0, Math.hypot(x, z) - r - 2) * 0.35 * HubCanvas.hills(x / 9 + 5, z / 9 + 5) * 2.2, 20);
        s.paved(0, r);
        GameMap m = new GameMap(s.c);
        // The figures stand in two rows around the back half, each on a step of its own.
        for (int i = 0; i < 9; i++) stand(m, s, 14.5, Math.toRadians(-90 + (i - 4) * 22.0), 1);
        for (int i = 0; i < 8; i++) stand(m, s, 19.5, Math.toRadians(-90 + (i - 3.5) * 22.0), 2);
        // A crystal over the back row, and gates left and right.
        crystal(s, 0, 4, -r - 5, 11);
        for (int side = -1; side <= 1; side += 2) gate(s, side * (r + 1), 0);
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(20 + i * 12.7);
            s.lampPost((int) Math.round(Math.cos(a) * (r - 1.6)), 1, (int) Math.round(Math.sin(a) * (r - 1.6)), 3);
        }
        fountain(s, 0, 13);
        s.grow(in, (r + 5.0) / (r + 19), 0.9, 8);
        edge(s, r + 16);
        m.spawns.add(new Spot(0.5, 1, 3.5, 180));
        m.box = new Box(-r - 20, -8, -r - 20, r + 20, 36, r + 20);
        s.c.join();
        return m;
    }

    private static void stand(GameMap m, Scene s, double far, double angle, int up) {
        int x = (int) Math.round(Math.cos(angle) * far);
        int z = (int) Math.round(Math.sin(angle) * far);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int h = 1; h <= up; h++) s.c.set(x + dx, h, z + dz, h < up ? s.look.brick : dx == 0 && dz == 0 ? "sea_lantern" : "smooth_quartz");
            }
        }
        m.figures.add(new Spot(x + 0.5, up + 1, z + 0.5, GameMap.yaw(x, z, 0, 3)));
    }

    /** An amethyst cluster as high as a house, with obsidian at its foot. */
    static void crystal(Scene s, int x, int y, int z, int high) {
        s.boulder(x, y - 3, z, 3.4);
        double[][] spikes = {{0, 0, 1, 1.9}, {0.5, 0.15, 0.7, 1.3}, {-0.45, 0.2, 0.62, 1.2}, {0.1, 0.5, 0.55, 1.2}, {-0.1, -0.5, 0.5, 1.1}, {0.75, -0.3, 0.4, 0.9}, {-0.8, -0.2, 0.42, 0.9}};
        for (double[] k : spikes) {
            double tall = high * k[2];
            for (double h = -2; h <= tall; h += 0.5) {
                double w = k[3] * (h < tall * 0.6 ? 1 : 1 - (h - tall * 0.6) / (tall * 0.42));
                double cx = x + k[0] * h;
                double cz = z + k[1] * h;
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        int bx = (int) Math.round(cx) + dx;
                        int bz = (int) Math.round(cz) + dz;
                        if (Math.hypot(bx - cx, bz - cz) > w) continue;
                        double c = s.chance(bx, (int) (y + h) + 60, bz);
                        s.c.set(bx, y + (int) Math.round(h), bz, c < 0.12 ? "sea_lantern" : c < 0.45 ? "purple_stained_glass" : c < 0.6 ? "magenta_stained_glass" : "amethyst_block");
                    }
                }
            }
        }
    }

    private static void gate(Scene s, int x, int z) {
        for (int d = -4; d <= 4; d++) {
            for (int h = 1; h <= 9; h++) {
                double far = Math.hypot(d, Math.max(0, h - 5));
                if (Math.abs(d) >= 3 && h <= 5 || h > 5 && far >= 2.6 && far <= 4.3) s.c.set(x, h, z + d, h == 5 ? s.look.accent : s.look.post);
            }
        }
        s.c.set(x, 8, z, s.look.brick);
        s.c.set(x, 7, z, "lantern[hanging=true]");
    }

    private static void fountain(Scene s, int x, int z) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                double far = Math.hypot(dx, dz);
                if (far > 3.4) continue;
                s.c.set(x + dx, 1, z + dz, far > 2.4 ? "smooth_quartz" : dx == 0 && dz == 0 ? "sea_lantern" : "water");
            }
        }
        s.c.set(x, 2, z, "amethyst_block");
        s.c.set(x, 3, z, "amethyst_cluster[facing=up]");
    }

    /** Nobody walks off the island by mistake. */
    private static void edge(Scene s, double radius) {
        int n = (int) Math.ceil(radius + 2);
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) {
            double far = Math.hypot(x, z);
            if (far > radius && far <= radius + 1.45) for (int y = -4; y <= 16; y++) s.c.add(x, y, z, "barrier");
        }
    }

    // ---- parkour

    /** A meadow with a pond and a figure for every course. */
    public static GameMap parkour() {
        int r = 13;
        Scene s = new Scene(Look.MEADOW, r + 20, -22, 26, 23);
        DoubleBinaryOperator in = Scene.round(r + 15);
        s.island(in, (x, z) -> Math.max(0, Math.hypot(x, z) - r - 1) * 0.3 * HubCanvas.hills(x / 7 + 5, z / 7 + 5) * 2, 17);
        s.paved(0, r);
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 6; i++) stand(m, s, 9.6, Math.toRadians(-90 + (i - 2.5) * 30.0), 1);
        // Blocks that lead up into the sky, to show what this place is about.
        String[] steps = {"lime_concrete", "yellow_concrete", "orange_concrete", "red_concrete", "gold_block"};
        for (int i = 0; i < 13; i++) {
            double a = Math.toRadians(-150 + i * 26);
            int x = (int) Math.round(Math.cos(a) * 16);
            int z = (int) Math.round(Math.sin(a) * 16);
            s.c.set(x, 4 + i, z, steps[Math.min(4, i / 3)]);
        }
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(15 + i * 21.4);
            s.lampPost((int) Math.round(Math.cos(a) * (r - 1.2)), 1, (int) Math.round(Math.sin(a) * (r - 1.2)), 2);
        }
        s.grow(in, (r + 4.0) / (r + 15), 0.9);
        edge(s, r + 12);
        m.spawns.add(new Spot(0.5, 1, 4.5, 180));
        m.box = new Box(-r - 16, -8, -r - 16, r + 16, 30, r + 16);
        s.c.join();
        return m;
    }

    // ---- crystal chaos

    /** How far players get from the middle of the arena, and the height of the platform they drop from. */
    public static final int CHAOS_RADIUS = 40;
    public static final int CHAOS_TOP = 42;
    public static final int CHAOS_CEILING = 34;
    public static final int CHAOS_BOTTOM = -12;
    /** As {@link #VERSION}, for the crystal arena alone. */
    public static final int CHAOS_VERSION = 2;

    /** A crater of ground that crystals blow up, with crystals and ruins, and over it a platform with a hole to jump into. */
    public static GameMap chaos() {
        int r = CHAOS_RADIUS;
        Scene s = new Scene(Look.ENDER, r + 16, -34, 58, 7);
        DoubleBinaryOperator hills = (x, z) -> {
            double far = Math.hypot(x, z);
            double in = (HubCanvas.hills(x / 10 + 3, z / 10 + 3) - 0.35) * 9 * smooth(5, 13, far);
            double wall = Math.max(0, far - r + 5) * 1.5 + smooth(r - 4, r + 6, far) * HubCanvas.hills(x / 5, z / 5) * 14;
            return Math.max(-2, in) + (far > r - 5 ? Math.min(24, wall) : 0);
        };
        s.island(Scene.round(r + 13), hills, 24);
        int n = r + 13;
        for (int x = -n; x <= n; x++) {
            for (int z = -n; z <= n; z++) {
                double far = Math.hypot(x, z);
                int y = s.ground(x, z);
                if (y == Integer.MIN_VALUE) continue;
                if (far <= r) {
                    for (int h = CHAOS_BOTTOM; h < y; h++) s.c.set(x, h, z, y - h < 4 ? "sandstone" : HubCanvas.pick(x, h, z, "purple_terracotta", "terracotta", "purple_terracotta", "sandstone"));
                    s.c.set(x, CHAOS_BOTTOM, z, "bedrock");
                }
                double patch = s.noise(x / 4.0 + 80, z / 4.0 + 80);
                String top = far > r - 4 ? HubCanvas.pick(x, y, z, "deepslate", "deepslate", "blackstone", "obsidian", "amethyst_block") : patch > 0.76 ? "obsidian" : patch < 0.25 ? "purple_terracotta" : "sandstone";
                if (top != null) for (int h = 0; h <= (far > r - 4 ? 3 : 0); h++) s.c.set(x, y - h, z, top);
            }
        }
        // The landing place in the middle, under the hole.
        s.disc(0, 5.4, "obsidian");
        s.ring(0, 3.4, 4.4, "purpur_block");
        s.c.set(0, 0, 0, "sea_lantern");
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + 0.3;
            double far = i % 2 == 0 ? 15 : 28;
            int x = (int) Math.round(Math.cos(a) * far);
            int z = (int) Math.round(Math.sin(a) * far);
            int y = Math.max(-1, level(s, x, z));
            if (i % 3 == 0) crystal(s, x, y + 2, z, 9);
            else if (i % 3 == 1) tower(s, x, y, z);
            else s.tree(x, y, z);
        }
        for (int i = 0; i < 26; i++) {
            double a = i * Math.PI * 2 / 26;
            int x = (int) Math.round(Math.cos(a) * (r + 5));
            int z = (int) Math.round(Math.sin(a) * (r + 5));
            if (i % 3 == 0) crystal(s, x, level(s, x, z) + 1, z, 6);
        }
        chaosTop(s, r);
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            double x = Math.round(Math.cos(a) * 7) + 0.5;
            double z = Math.round(Math.sin(a) * 7) + 0.5;
            m.spawns.add(new Spot(x, CHAOS_TOP + 1, z, GameMap.yaw(x, z, 0.5, 0.5)));
        }
        m.box = new Box(-r - 2, CHAOS_BOTTOM, -r - 2, r + 2, CHAOS_CEILING, r + 2);
        m.open = (x, y, z) -> y > CHAOS_BOTTOM && y < CHAOS_CEILING - 1 && Math.hypot(x, z) <= r - 1;
        s.c.join();
        return m;
    }

    private static int level(Scene s, int x, int z) {
        for (int y = 30; y > -20; y--) if (HubCanvas.full(s.c.at(x, y, z))) return y;
        return 0;
    }

    private static double smooth(double from, double to, double at) {
        double t = Math.max(0, Math.min(1, (at - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /** A broken tower to climb and hide in. */
    private static void tower(Scene s, int x, int y, int z) {
        for (int h = -2; h <= 9; h++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    double far = Math.hypot(dx, dz);
                    if (far > 3.5) continue;
                    boolean wall = far > 2.4;
                    boolean floor = h == 0 || h == 5 && !(dx == 1 && Math.abs(dz) < 2);
                    boolean door = h >= 1 && h <= 3 && (Math.abs(dx) < 1 || Math.abs(dz) < 1);
                    boolean broken = h > 6 && s.chance(x + dx, h, z + dz) < (h - 6) * 0.28;
                    s.c.set(x + dx, y + h, z + dz, wall && !door && !broken || floor ? s.chance(x + dx, h + 9, z + dz) < 0.25 ? "obsidian" : wall ? "end_stone_bricks" : "purpur_block" : h > 0 ? null : "end_stone");
                }
            }
        }
        // Steps up to its floor.
        for (int h = 1; h <= 4; h++) s.c.set(x + 1, y + h, z + h - 3 + (h > 3 ? 0 : 1), "purpur_block");
    }

    private static void chaosTop(Scene s, int r) {
        int top = CHAOS_TOP;
        // An invisible roof with a glass shaft through it.
        for (int x = -r - 2; x <= r + 2; x++) {
            for (int z = -r - 2; z <= r + 2; z++) {
                double far = Math.hypot(x, z);
                if (far <= 3.3 || far > r + 1.45) continue;
                s.c.set(x, CHAOS_CEILING, z, "barrier");
                if (far > r) for (int y = 0; y < CHAOS_CEILING; y++) s.c.add(x, y, z, "barrier");
            }
        }
        for (int y = CHAOS_CEILING - 1; y < top - 1; y++) s.ring(y, 3.3, 4.3, y % 4 == 0 ? "crying_obsidian" : "purple_stained_glass");
        // The platform: an island of its own.
        for (int down = 0; down <= 6; down++) {
            double w = 13 - down * down * 0.24;
            for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
                double far = Math.hypot(x, z);
                if (far > 4.3 && far <= w + s.chance(x, down + 70, z) * (down == 0 ? 0 : 1.6)) s.c.set(x, top - down, z, down == 0 ? null : down < 3 ? "end_stone" : "deepslate");
            }
        }
        for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) {
            double far = Math.hypot(x, z);
            if (far <= 3.3 || far > 12.4) continue;
            boolean ray = Math.abs(x) < 1 || Math.abs(z) < 1 || Math.abs(Math.abs(x) - Math.abs(z)) < 1;
            s.c.set(x, top, z, far <= 4.4 ? "crying_obsidian" : far > 11.4 ? "end_stone_bricks" : ray ? "purple_concrete" : "purpur_block");
            if (far > 11.4) {
                s.c.set(x, top + 1, z, "end_stone_brick_wall");
                for (int h = 2; h <= 6; h++) s.c.set(x, top + h, z, "barrier");
            }
        }
        for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) if (Math.hypot(x, z) <= 12.4) s.c.set(x, top + 7, z, "barrier");
        for (int i = 0; i < 4; i++) {
            double a = Math.PI / 8 + i * Math.PI / 2;
            int x = (int) Math.round(Math.cos(a) * 10);
            int z = (int) Math.round(Math.sin(a) * 10);
            for (int h = 1; h <= 3; h++) s.c.set(x, top + h, z, h < 3 ? "purpur_pillar" : "sea_lantern");
        }
    }
}
