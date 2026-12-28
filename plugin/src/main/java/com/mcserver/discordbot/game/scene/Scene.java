package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import com.mcserver.discordbot.game.hub.HubNature;

import java.util.function.DoubleBinaryOperator;

/**
 * Draws a floating island with trees, rocks and flowers in one {@link Look}, for a map to stand on. The middle is 0, 0
 * and the ground people walk on is the top of height 0. The same seed always draws the same. Pure.
 */
public final class Scene {

    public final HubCanvas c;
    public final Look look;
    private final HubNature nature;
    private final int seed;

    /** @param wide blocks from the middle to every side @param low the lowest height, below 0 @param high the highest */
    public Scene(Look look, int wide, int low, int high, int seed) {
        this(look, wide, wide, low, high, seed);
    }

    public Scene(Look look, int wideX, int wideZ, int low, int high, int seed) {
        this.look = look;
        this.seed = seed;
        c = new HubCanvas(-wideX, low, -wideZ, wideX, high, wideZ);
        nature = new HubNature(c);
    }

    /** By chance, but always the same at the same place. */
    public double chance(int x, int salt, int z) {
        return HubCanvas.chance(x + seed * 31, salt, z - seed * 17);
    }

    public double noise(double x, double z) {
        return HubCanvas.noise(x + seed * 13.7, z + seed * 5.3);
    }

    // ---- land

    /**
     * The island: earth on top, rock that gets narrower below.
     *
     * @param inside 0 in the middle, 1 at the shore
     * @param height of the ground at a place
     */
    public void island(DoubleBinaryOperator inside, DoubleBinaryOperator height, int deep) {
        for (int x = c.minX; x < c.minX + c.sizeX; x++) {
            for (int z = c.minZ; z < c.minZ + c.sizeZ; z++) {
                double in = inside.applyAsDouble(x, z) + (noise(x / 7.0, z / 7.0) - 0.5) * 0.16;
                if (in >= 1) continue;
                int top = (int) Math.round(height.applyAsDouble(x, z));
                double thick = 2 + deep * Math.pow(1 - in, 0.7) * (0.65 + noise(x / 4.0 + 50, z / 4.0) * 0.6);
                for (int down = 0; down <= thick; down++) c.set(x, top - down, z, down == 0 ? look.top : down < 3 ? look.under : deep(x, top - down, z));
            }
        }
    }

    private String deep(int x, int y, int z) {
        return switch (look) {
            case MEADOW, BLOSSOM, FROST -> HubCanvas.pick(x, y, z, "stone", "stone", "stone", "andesite", "cobblestone", "stone", "tuff");
            case EMBER -> HubCanvas.pick(x, y, z, "blackstone", "netherrack", "basalt", "blackstone", "blackstone", "magma_block");
            default -> look.deep;
        };
    }

    public static DoubleBinaryOperator round(double radius) {
        return (x, z) -> Math.hypot(x, z) / radius;
    }

    public static DoubleBinaryOperator oblong(double wideX, double wideZ) {
        return (x, z) -> Math.pow(Math.pow(Math.abs(x) / wideX, 4) + Math.pow(Math.abs(z) / wideZ, 4), 0.25);
    }

    /** The height of the ground, or {@code Integer.MIN_VALUE} where there is none. */
    public int ground(int x, int z) {
        for (int y = c.minY + c.sizeY - 1; y >= c.minY; y--) {
            String b = c.at(x, y, z);
            if (b != null && b.equals(look.top)) return y;
            if (b != null) return Integer.MIN_VALUE; // something stands there
        }
        return Integer.MIN_VALUE;
    }

    /** Trees, rocks and flowers on the ground between two distances, as {@code inside} counts them. */
    public void grow(DoubleBinaryOperator inside, double from, double to) {
        grow(inside, from, to, 7);
    }

    /** @param apart one tree at most in every square of this size */
    public void grow(DoubleBinaryOperator inside, double from, double to, int apart) {
        for (int gx = Math.floorDiv(c.minX, apart); gx <= Math.floorDiv(-c.minX, apart); gx++) {
            for (int gz = Math.floorDiv(c.minZ, apart); gz <= Math.floorDiv(-c.minZ, apart); gz++) {
                int x = gx * apart + (int) (chance(gx, 1, gz) * (apart - 2));
                int z = gz * apart + (int) (chance(gx, 2, gz) * (apart - 2));
                double in = inside.applyAsDouble(x, z);
                int y = ground(x, z);
                if (in < from || in > to || y == Integer.MIN_VALUE) continue;
                double what = chance(gx, 3, gz);
                if (what < 0.62) tree(x, y, z);
                else if (what < 0.82) boulder(x, y, z, 1.2 + chance(gx, 4, gz) * 1.3);
            }
        }
        for (int x = c.minX; x < c.minX + c.sizeX; x++) {
            for (int z = c.minZ; z < c.minZ + c.sizeZ; z++) {
                double in = inside.applyAsDouble(x, z);
                if (in < from || in > to || chance(x, 5, z) > (noise(x / 5.0, z / 5.0) > 0.55 ? 0.35 : 0.1)) continue;
                int y = ground(x, z);
                if (y == Integer.MIN_VALUE || c.at(x, y + 1, z) != null) continue;
                String flower = plant(x, z);
                if (flower != null) c.set(x, y + 1, z, flower);
            }
        }
    }

    private String plant(int x, int z) {
        if (look.flowers[0] == null) return null;
        if ((look == Look.MEADOW || look == Look.BLOSSOM) && chance(x, 6, z) < 0.5) return "fern";
        // Snow and sandstone hold no plants.
        if (look == Look.FROST || look == Look.DESERT) return null;
        return look.flowers[(int) (chance(x, 7, z) * look.flowers.length)];
    }

    public void tree(int x, int y, int z) {
        switch (look) {
            case MEADOW -> {
                if (chance(x, 8, z) < 0.3) nature.birch(x, y, z);
                else nature.oak(x, y, z);
            }
            case BLOSSOM -> cherry(x, y, z);
            case FROST -> nature.spruce(x, y, z, 8 + (int) (chance(x, 9, z) * 6));
            case EMBER -> fungus(x, y, z);
            case DESERT -> palm(x, y, z);
            case ENDER -> spike(x, y, z);
        }
    }

    public void boulder(int x, int y, int z, double r) {
        if (look == Look.MEADOW || look == Look.BLOSSOM || look == Look.FROST) {
            nature.rock(x, y, z, r);
            return;
        }
        int n = (int) Math.ceil(r);
        String of = look == Look.DESERT ? "red_sandstone" : look == Look.EMBER ? "blackstone" : "obsidian";
        for (int a = -n; a <= n; a++) for (int b = 0; b <= n; b++) for (int d = -n; d <= n; d++) if (a * a + b * b * 1.4 + d * d <= r * r * (0.8 + chance(x + a, y + b, z + d) * 0.4)) c.set(x + a, y + b, z + d, of);
    }

    private void cherry(int x, int y, int z) {
        int tall = 4 + (int) (chance(x, 10, z) * 3);
        double lean = chance(x, 11, z) * Math.PI * 2;
        double tx = x + Math.cos(lean) * 2.4;
        double tz = z + Math.sin(lean) * 2.4;
        nature.limb(x, y + 1, z, x, y + tall, z, 0.3, 0.3, "cherry_wood");
        nature.limb(x, y + tall - 1, z, tx, y + tall + 2, tz, 0.3, 0.2, "cherry_wood");
        nature.limb(x, y + tall - 1, z, x - Math.cos(lean) * 2, y + tall + 1.5, z - Math.sin(lean) * 2, 0.3, 0.2, "cherry_wood");
        nature.crown(tx, y + tall + 2.6, tz, 3.3, 1.9, "cherry");
        nature.crown(x - Math.cos(lean) * 2.2, y + tall + 2, z - Math.sin(lean) * 2.2, 2.9, 1.7, "cherry");
    }

    private void fungus(int x, int y, int z) {
        int tall = 6 + (int) (chance(x, 12, z) * 5);
        c.fill(x, y + 1, z, x, y + tall, z, "crimson_stem");
        for (int h = -2; h <= 1; h++) {
            double r = h == 1 ? 1.5 : 3 + h * -0.25;
            for (int a = -4; a <= 4; a++) {
                for (int d = -4; d <= 4; d++) {
                    double far = Math.hypot(a, d);
                    if (far > r + 0.4 || h < 0 && far < r - 0.7 || h == -2 && chance(x + a, 13, z + d) < 0.5) continue;
                    c.add(x + a, y + tall + h, z + d, chance(x + a, h + 14, z + d) < 0.1 ? "shroomlight" : "nether_wart_block");
                }
            }
        }
    }

    private void palm(int x, int y, int z) {
        int tall = 6 + (int) (chance(x, 15, z) * 3);
        double lean = chance(x, 16, z) * Math.PI * 2;
        double tx = x + Math.cos(lean) * 2;
        double tz = z + Math.sin(lean) * 2;
        nature.limb(x, y + 1, z, tx, y + tall, tz, 0.2, 0.2, "stripped_jungle_log");
        int px = (int) Math.round(tx);
        int pz = (int) Math.round(tz);
        for (int[] way : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}}) {
            int reach = way[0] != 0 && way[1] != 0 ? 3 : 4;
            for (int i = 0; i <= reach; i++) c.add(px + way[0] * i, y + tall + 1 - (i == reach ? 2 : i >= reach - 1 ? 1 : 0), pz + way[1] * i, "jungle_leaves[persistent=true]");
        }
    }

    private void spike(int x, int y, int z) {
        int tall = 7 + (int) (chance(x, 17, z) * 8);
        for (int h = 0; h <= tall; h++) {
            double r = 1.7 * (1 - h / (double) (tall + 1)) + 0.3;
            for (int a = -2; a <= 2; a++) for (int d = -2; d <= 2; d++) if (Math.hypot(a, d) <= r) c.set(x + a, y + h, z + d, chance(x + a, h + 18, z + d) < 0.18 ? "crying_obsidian" : "obsidian");
        }
        c.set(x, y + tall + 1, z, "end_rod");
    }

    /** A thick line, and a cloud of leaves, for things a map draws itself. */
    public HubNature nature() {
        return nature;
    }

    // ---- floors and walls

    public void disc(int y, double radius, String block) {
        ring(y, -1, radius, block);
    }

    /** Everything further from the middle than {@code from} and not further than {@code to}. */
    public void ring(int y, double from, double to, String block) {
        int n = (int) Math.ceil(to);
        for (int x = -n; x <= n; x++) for (int z = -n; z <= n; z++) if (Math.hypot(x, z) > from && Math.hypot(x, z) <= to) c.set(x, y, z, block);
    }

    /** A paved round square: a star in the middle, rings and rays. */
    public void paved(int y, double radius) {
        int n = (int) Math.ceil(radius);
        for (int x = -n; x <= n; x++) {
            for (int z = -n; z <= n; z++) {
                double r = Math.hypot(x, z);
                if (r > radius) continue;
                double turn = Math.abs(Math.sin(4 * Math.atan2(z, x)));
                boolean star = r < radius * 0.42 && r < radius * 0.42 * (1 - turn * 0.55);
                boolean line = Math.abs(r - radius * 0.55) < 0.6 || r > radius - 1.1;
                boolean ray = r > radius * 0.55 && (Math.abs(x) < 1 || Math.abs(z) < 1 || Math.abs(Math.abs(x) - Math.abs(z)) < 1);
                c.set(x, y, z, line ? look.brick : star || ray ? look.accent : look.floor);
            }
        }
    }

    /** A post with a lamp on top. */
    public void lampPost(int x, int y, int z, int high) {
        for (int h = 0; h < high; h++) c.set(x, y + h, z, h == 0 ? look.brick : look.fence);
        c.set(x, y + high, z, look.lamp);
    }

    /** A low wall around a round place, with posts, and an invisible one on top of it that nobody gets over. */
    public void fence(double radius, int y, int ceiling, int posts) {
        int n = (int) Math.ceil(radius + 1);
        for (int x = -n; x <= n; x++) {
            for (int z = -n; z <= n; z++) {
                double r = Math.hypot(x, z);
                if (r > radius + 1.45) continue;
                if (r <= radius) {
                    c.set(x, ceiling, z, "barrier");
                    continue;
                }
                double part = (Math.atan2(z, x) / (2 * Math.PI) + 1) * posts % 1;
                boolean post = Math.min(part, 1 - part) * 2 * Math.PI * radius / posts < 1;
                for (int h = y; h <= ceiling; h++) {
                    int up = h - y;
                    c.set(x, h, z, up == 0 ? look.brick : post && up <= 3 ? up == 3 ? look.lamp.equals("end_rod") ? "sea_lantern" : "shroomlight" : look.post : up == 1 ? slab() : "barrier");
                }
                for (int h = 1; h <= 3; h++) c.set(x, y - h, z, look.brick);
            }
        }
    }

    private String slab() {
        return switch (look) {
            case MEADOW -> "stone_brick_slab";
            case BLOSSOM -> "cherry_slab";
            case DESERT -> "cut_sandstone_slab";
            case FROST -> "spruce_slab";
            case EMBER -> "polished_blackstone_brick_slab";
            case ENDER -> "end_stone_brick_slab";
        };
    }
}
