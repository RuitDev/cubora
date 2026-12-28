package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import com.mcserver.discordbot.game.scene.GameMap.Box;
import com.mcserver.discordbot.game.scene.GameMap.Spot;

import java.util.function.DoubleBinaryOperator;

/**
 * Every ready-made map, drawn from a few rules instead of being stored: floating islands in a {@link Look} with the
 * ground of the game in the middle. The same map, look and seed always give the same blocks. Pure.
 */
public enum Maps {
    /** A round garden to fight in. */
    FIELD,
    /** The same with ruins to hide behind. */
    COVER,
    /** Ground to dig and build in, five blocks deep. */
    LAND,
    /** A small round platform over nothing. */
    RING,
    SPLEEF, TNTRUN,
    /** Ruins on hills for many players. */
    RUINS,
    /** Two bases with a river between them. */
    RIVER,
    /** What stands around the two islands of a bridge duel. */
    BRIDGE;

    /** Raise it when a map changes, so that servers build it again. */
    public static final int VERSION = 1;

    public GameMap draw(Look look, int seed) {
        GameMap m = switch (this) {
            case FIELD -> field(look, seed, false);
            case COVER -> field(look, seed, true);
            case LAND -> land(look, seed);
            case RING -> ring(look, seed);
            case SPLEEF -> discs(look, seed, 15, "snow_block", 2);
            case TNTRUN -> discs(look, seed, 15, "tnt", 3);
            case RUINS -> ruins(look, seed);
            case RIVER -> river(look, seed);
            case BRIDGE -> bridge(look, seed);
        };
        m.blocks.join();
        return m;
    }

    /** How far from the middle a map reaches. */
    public static final int REACH = 56;

    private static double smooth(double from, double to, double at) {
        double t = Math.max(0, Math.min(1, (at - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /** Flat inside, hills outside. */
    private static DoubleBinaryOperator outsideHills(Scene s, double flat, double high) {
        return (x, z) -> smooth(flat, flat + 9, Math.hypot(x, z)) * (HubCanvas.hills(x / 9 + 90, z / 9 + 40) * high - 0.6);
    }

    /** Blocks of a second kind strewn over a round floor. */
    private static void strew(Scene s, double radius, String block, double share) {
        int n = (int) radius;
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) if (Math.hypot(x, z) <= radius && s.noise(x / 3.5 + 200, z / 3.5) > 1 - share && s.look.top.equals(s.c.at(x, 0, z))) s.c.set(x, 0, z, block);
    }

    private static String patch(Look look) {
        return switch (look) {
            case MEADOW -> "moss_block";
            case BLOSSOM -> "pink_concrete_powder";
            case DESERT -> "smooth_red_sandstone";
            case FROST -> "calcite";
            case EMBER -> "netherrack";
            case ENDER -> "purpur_block";
        };
    }

    // ---- duels

    private static GameMap field(Look look, int seed, boolean ruins) {
        int r = ruins ? 22 : 17;
        Scene s = new Scene(look, r + 15, -20, 22, seed);
        s.island(Scene.round(r + 12), outsideHills(s, r + 2, 5), 15);
        if (look != Look.BLOSSOM) strew(s, r, patch(look), 0.4);
        s.ring(0, r - 1.6, r, look.brick);
        s.paved(0, ruins ? 5.4 : 7.4);
        if (ruins) {
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + i * Math.PI / 2;
                column(s, (int) Math.round(Math.cos(a) * 12), 1, (int) Math.round(Math.sin(a) * 12), 5 - i % 2 * 2);
                double b = i * Math.PI / 2;
                boolean along = i % 2 == 0;
                int wx = (int) Math.round(Math.cos(b) * (along ? 8 : 16));
                int wz = (int) Math.round(Math.sin(b) * (along ? 8 : 16));
                for (int d = -3; d <= 3; d++) {
                    int high = 3 - Math.abs(d + (i < 2 ? 1 : -1)) / 2;
                    for (int h = 1; h <= high; h++) s.c.set(wx + (along ? 0 : d), h, wz + (along ? d : 0), h == high && d % 2 != 0 ? look.accent : look.brick);
                }
            }
        }
        int ceiling = 16;
        s.fence(r, 1, ceiling, 12);
        s.grow(Scene.round(r + 12), (r + 4.0) / (r + 12), 0.93);
        GameMap m = new GameMap(s.c);
        double far = ruins ? 18 : 10;
        m.spawns.add(new Spot(0.5 - far, 1, 0.5, -90));
        m.spawns.add(new Spot(0.5 + far, 1, 0.5, 90));
        m.box = new Box(-r - 1, -2, -r - 1, r + 1, ceiling, r + 1);
        return m;
    }

    private static void column(Scene s, int x, int y, int z, int high) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) s.c.set(x + dx, y, z + dz, s.look.brick);
        for (int h = 1; h <= high; h++) s.c.set(x, y + h, z, s.look.post);
        if (high < 5) return;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) s.c.set(x + dx, y + high + 1, z + dz, s.look.brick);
        s.c.set(x, y + high + 2, z, "sea_lantern");
    }

    private static final int DEEP = 5;

    private static GameMap land(Look look, int seed) {
        int r = 24;
        Scene s = new Scene(look, r + 14, -20, 26, seed);
        s.island(Scene.round(r + 11), outsideHills(s, r + 2, 5), 15);
        strew(s, r, patch(look), 0.35);
        for (int y = -DEEP; y < 0; y++) s.disc(y, r, y > -3 ? look.under : look.deep);
        s.disc(-DEEP - 1, r + 1.5, "bedrock");
        int ceiling = 22;
        s.fence(r, 1, ceiling, 16);
        for (int y = -DEEP; y < 1; y++) s.ring(y, r, r + 1.45, look.brick);
        s.grow(Scene.round(r + 11), (r + 4.0) / (r + 11), 0.93);
        GameMap m = new GameMap(s.c);
        m.spawns.add(new Spot(-13.5, 1, 0.5, -90));
        m.spawns.add(new Spot(14.5, 1, 0.5, 90));
        m.box = new Box(-r - 1, -DEEP - 1, -r - 1, r + 1, ceiling, r + 1);
        m.open = (x, y, z) -> y >= -DEEP && y <= ceiling - 3 && Math.hypot(x, z) <= r;
        return m;
    }

    // ---- over nothing

    /** Land all around a hole. */
    private static Scene atoll(Look look, int seed, double hole, int up) {
        int wide = (int) hole + 23;
        Scene s = new Scene(look, wide, -30, 24, seed);
        double mid = hole + 9;
        DoubleBinaryOperator in = (x, z) -> Math.abs(Math.hypot(x, z) - mid) / 10;
        s.island(in, (x, z) -> up + HubCanvas.hills(x / 10 + 30, z / 10) * 5 - 2 + smooth(mid, mid + 9, Math.hypot(x, z)) * 3, 11);
        s.grow(in, 0, 0.72, 8);
        return s;
    }

    private static GameMap ring(Look look, int seed) {
        Scene s = atoll(look, seed, 17, -4);
        for (int h = 1; h <= 14; h++) s.disc(-h, h < 3 ? 6.3 - h * 1.3 : 2.4 - h * 0.13, h == 1 ? look.brick : look.deep);
        s.paved(0, 6.4);
        s.ring(0, 5.4, 6.4, "white_concrete");
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 8; i++) {
            double a = (i % 2 == 0 ? Math.PI : 0) + i / 2 * Math.PI / 4;
            m.spawns.add(new Spot(0.5 + Math.round(Math.cos(a) * 3), 1, 0.5 + Math.round(Math.sin(a) * 3), GameMap.yaw(Math.cos(a), Math.sin(a), 0, 0)));
        }
        m.box = new Box(-12, -14, -12, 12, 14, 12);
        m.out = -1.5;
        return m;
    }

    private static GameMap discs(Look look, int seed, int r, String floor, int count) {
        Scene s = atoll(look, seed, r + 6, -3);
        int apart = 8;
        for (int i = 0; i < count; i++) s.disc(-i * apart, r + 0.4, floor);
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI * 2 / 16 + (i % 2) * 0.1;
            int x = (int) Math.round(Math.cos(a) * (r - 4));
            int z = (int) Math.round(Math.sin(a) * (r - 4));
            m.spawns.add(new Spot(x + 0.5, 1, z + 0.5, GameMap.yaw(x, z, 0, 0)));
        }
        m.floor = floor;
        m.box = new Box(-r - 3, -count * apart - 1, -r - 3, r + 3, 14, r + 3);
        m.out = -(count - 1) * apart - 3.0;
        return m;
    }

    private static GameMap bridge(Look look, int seed) {
        Scene s = new Scene(look, 52, -26, 34, seed);
        // The two islands the game is played between; Bridge puts the floor on them.
        for (int end = -1; end <= 1; end += 2) {
            for (int down = 1; down <= 12; down++) {
                double w = 4.7 * Math.pow(1 - down / 13.0, 0.6);
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dz = -3; dz <= 3; dz++) {
                        if (Math.hypot(dx, dz * 1.3) <= w + s.chance(dx, down, dz) * 0.7) s.c.set(end * 15 + dx, -down, dz, down == 1 ? look.brick : down < 4 ? look.under : HubCanvas.pick(dx, down, dz, look.deep, look.deep, "cobblestone"));
                    }
                }
            }
        }
        double[][] islets = {{0, 33, 12, -6}, {-26, -31, 11, -3}, {27, -33, 12, -9}, {-34, 27, 10, 2}, {36, 27, 11, -4}, {2, -37, 9, 4}};
        for (double[] i : islets) {
            DoubleBinaryOperator in = (x, z) -> Math.hypot(x - i[0], z - i[1]) / i[2];
            s.island(in, (x, z) -> i[3] + HubCanvas.hills(x / 8, z / 8) * 3, 12);
            s.grow(in, 0, 0.7, 6);
        }
        GameMap m = new GameMap(s.c);
        m.box = new Box(-35, -10, -20, 35, 20, 20);
        return m;
    }

    // ---- many players

    private static GameMap ruins(Look look, int seed) {
        int r = 27;
        Scene s = new Scene(look, r + 14, -22, 26, seed);
        DoubleBinaryOperator hill = (x, z) -> {
            double far = Math.hypot(x, z);
            double in = (HubCanvas.hills(x / 8 + 10, z / 8 + 10) * 4.4 - 1.2) * smooth(6, 11, far) * (1 - smooth(19, 24, far));
            return far > r + 1 ? smooth(r + 2, r + 10, far) * (HubCanvas.hills(x / 9 + 90, z / 9) * 6 - 0.6) : Math.max(0, in);
        };
        s.island(Scene.round(r + 11), hill, 16);
        s.paved(0, 6.4);
        // A shrine in the middle: three steps up, four columns, a roof ring.
        s.disc(1, 4.3, look.brick);
        s.disc(2, 2.6, look.accent);
        for (int i = 0; i < 4; i++) {
            int x = i < 2 ? -3 : 3;
            int z = i % 2 == 0 ? -3 : 3;
            for (int h = 2; h <= 6; h++) s.c.set(x, h, z, look.post);
        }
        for (int d = -3; d <= 3; d++) for (int side = -3; side <= 3; side += 6) {
            s.c.set(d, 7, side, look.brick);
            s.c.set(side, 7, d, look.brick);
        }
        s.c.set(0, 3, 0, "sea_lantern");
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9 + s.chance(i, 40, 0) * 0.4;
            double far = 12 + s.chance(i, 41, 0) * 6;
            int x = (int) Math.round(Math.cos(a) * far);
            int z = (int) Math.round(Math.sin(a) * far);
            int y = s.ground(x, z);
            if (y == Integer.MIN_VALUE) continue;
            if (i % 3 == 0) column(s, x, y + 1, z, 5);
            else if (i % 3 == 1) wall(s, x, y, z, i % 2 == 0);
            else s.boulder(x, y, z, 2.1);
        }
        int ceiling = 22;
        s.fence(r, 1, ceiling, 16);
        s.grow(Scene.round(r + 11), (r + 4.0) / (r + 11), 0.93);
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI * 2 / 16;
            int x = (int) Math.round(Math.cos(a) * 23.5);
            int z = (int) Math.round(Math.sin(a) * 23.5);
            m.spawns.add(new Spot(x + 0.5, Math.max(0, s.ground(x, z)) + 1, z + 0.5, GameMap.yaw(x, z, 0, 0)));
        }
        m.box = new Box(-r - 1, -3, -r - 1, r + 1, ceiling, r + 1);
        return m;
    }

    /** A broken wall with a window. */
    private static void wall(Scene s, int x, int y, int z, boolean along) {
        for (int d = -3; d <= 3; d++) {
            int high = 4 - (int) (s.chance(x + d, 42, z) * 3);
            for (int h = -2; h <= high; h++) {
                if (Math.abs(d) == 1 && h == 2) continue;
                s.c.set(x + (along ? d : 0), y + h, z + (along ? 0 : d), s.chance(x + d, h + 43, z) < 0.2 ? s.look.accent : s.look.brick);
            }
        }
    }

    private static GameMap river(Look look, int seed) {
        int wx = 36;
        int wz = 19;
        Scene s = new Scene(look, wx + 14, wz + 14, -22, 26, seed);
        DoubleBinaryOperator in = Scene.oblong(wx + 10, wz + 10);
        s.island(in, (x, z) -> {
            boolean inside = Math.abs(x) <= wx + 1 && Math.abs(z) <= wz + 1;
            double out = Math.max(Math.abs(x) - wx, Math.abs(z) - wz);
            // The same for both teams: the map is turned half around, not mirrored.
            double same = (HubCanvas.hills(x / 8 + 20, z / 8 + 20) + HubCanvas.hills(-x / 8 + 20, -z / 8 + 20)) / 2;
            double open = smooth(5, 10, Math.abs(x)) * (1 - smooth(21, 26, Math.abs(x))) * (1 - smooth(wz - 4, wz - 1, Math.abs(z)));
            return inside ? Math.max(0, same * 5 - 1.2) * open : smooth(1, 9, out) * (HubCanvas.hills(x / 9 + 90, z / 9) * 6 - 0.6);
        }, 15);
        // The river with its bed, and three ways across.
        for (int z = -wz; z <= wz; z++) {
            int mid = (int) Math.round(Math.sin(z / 6.0) * 2);
            for (int x = mid - 3; x <= mid + 3; x++) {
                boolean shore = Math.abs(x - mid) == 3;
                s.c.set(x, 0, z, shore ? look.brick : look.pool);
                s.c.set(x, -1, z, look.brick);
                s.c.set(x, -2, z, look.deep);
            }
        }
        for (int way = -1; way <= 1; way++) {
            int z0 = way * 12;
            for (int x = -7; x <= 7; x++) {
                for (int d = -2; d <= 2; d++) {
                    if (Math.abs(x) <= 6) s.c.set(x, 0, z0 + d, Math.abs(d) == 2 ? look.brick : way == 0 ? look.accent : look.floor);
                    if (Math.abs(d) == 2 && x % 3 == 0) s.c.set(x, 1, z0 + d, look.fence);
                }
            }
            for (int x = -6; x <= 6; x += 12) for (int d = -2; d <= 2; d += 4) s.lampPost(x, 1, z0 + d, 2);
        }
        for (int side = -1; side <= 1; side += 2) {
            String colour = side < 0 ? "red" : "blue";
            int bx = side * 30;
            for (int x = -4; x <= 5; x++) {
                for (int z = -7; z <= 7; z++) {
                    boolean edge = Math.abs(z) == 7 || x == -4;
                    s.c.set(bx + side * x, 0, z, edge ? look.brick : (x + z & 1) == 0 ? colour + "_concrete" : look.floor);
                }
            }
            // A gate behind the base in the colour of the team.
            for (int z = -5; z <= 5; z++) {
                int high = Math.abs(z) >= 4 ? 7 : -1;
                for (int h = 1; h <= high; h++) s.c.set(bx + side * 5, h, z, look.brick);
                for (int h = 8; h <= 9; h++) s.c.set(bx + side * 5, h, z, h == 8 ? look.brick : colour + "_terracotta");
                if (Math.abs(z) < 4) for (int h = 1; h <= 7; h++) s.c.set(bx + side * 5, h, z, h > 4 - Math.abs(z) % 2 ? colour + "_wool" : null);
            }
            s.c.fill(bx + side * -1, 0, 1, bx + side * 1, 0, -1, colour + "_glazed_terracotta");
            s.c.set(bx, 0, 0, "sea_lantern");
        }
        // The same cover on both halves.
        for (int[] at : new int[][] {{-13, -8, 0}, {-19, 6, 1}, {-15, 14, 2}, {-22, -13, 2}, {-9, 7, 0}}) {
            for (int half = 1; half >= -1; half -= 2) {
                int x = at[0] * half;
                int z = at[1] * half;
                int y = s.ground(x, z);
                if (y == Integer.MIN_VALUE) continue;
                if (at[2] == 0) for (int d = -2; d <= 2; d++) for (int h = -2; h <= (Math.abs(d) == 2 ? 1 : 2); h++) s.c.set(x, y + h, z + d, h == 2 ? look.accent : look.brick);
                else if (at[2] == 1) column(s, x, y + 1, z, 5);
                else for (int a = 0; a <= 1; a++) for (int b = 0; b <= 1; b++) for (int h = -1; h <= 2 - a * b; h++) s.c.set(x + a * half, y + h, z + b * half, look.deep);
            }
        }
        // The walls around it.
        int ceiling = 20;
        for (int x = -wx - 1; x <= wx + 1; x++) {
            for (int z = -wz - 1; z <= wz + 1; z++) {
                if (Math.abs(x) <= wx && Math.abs(z) <= wz) {
                    s.c.set(x, ceiling, z, "barrier");
                    continue;
                }
                boolean post = (Math.abs(x) == wx + 1 ? z : x) % 6 == 0;
                for (int h = -2; h <= ceiling; h++) s.c.set(x, h, z, h <= 1 ? look.brick : post && h <= 3 ? h == 3 ? "shroomlight" : look.post : "barrier");
            }
        }
        s.grow(in, 0.86, 0.96);
        GameMap m = new GameMap(s.c);
        for (int i = 0; i < 8; i++) {
            int x = 27 + i / 4 * 2;
            int z = -5 + i % 4 * 3 + i / 4;
            m.red.add(new Spot(-x + 0.5, 1, z + 0.5, -90));
            m.blue.add(new Spot(x + 0.5, 1, -z + 0.5, 90));
        }
        m.redFlag = new int[] {-32, 1, 0};
        m.blueFlag = new int[] {32, 1, 0};
        m.box = new Box(-wx - 1, -3, -wz - 1, wx + 1, ceiling, wz + 1);
        return m;
    }
}
