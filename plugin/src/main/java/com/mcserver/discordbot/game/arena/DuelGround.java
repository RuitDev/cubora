package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.SavedLocation;

/**
 * The ground a duel from {@code /duels} is fought on: a walled garden in the air, closed at the top so that nobody
 * leaves it with an ender pearl. On LAND players may dig and build; {@link Duels} puts every block back afterwards.
 * Pure: it only says which block goes where.
 */
final class DuelGround {

    /** Floor, what lies below it, wall. */
    private static final String[][] LOOKS = {
            {"GRASS_BLOCK", "DIRT", "STONE_BRICKS"},
            {"SMOOTH_SANDSTONE", "SANDSTONE", "CUT_SANDSTONE"},
            {"SNOW_BLOCK", "STONE", "SPRUCE_PLANKS"},
            {"MOSS_BLOCK", "STONE", "MOSSY_STONE_BRICKS"}};
    static final int LOOK_COUNT = LOOKS.length;
    private static final int WALL = 4;

    private final DuelKit.Ground kind;
    private final int x;
    private final int y;
    private final int z;
    private final int radius;
    private final int depth;
    private final int height;
    private final String[] look;

    /** @param y the lowest layer, which nothing breaks */
    DuelGround(DuelKit.Ground kind, int x, int y, int z, int look) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.look = LOOKS[Math.floorMod(look, LOOKS.length)];
        this.radius = kind == DuelKit.Ground.FIELD ? 17 : 23;
        this.depth = kind == DuelKit.Ground.LAND ? 5 : 1;
        this.height = depth + (kind == DuelKit.Ground.LAND ? 18 : 14);
    }

    Region region() {
        return new Region(x - radius, y, z - radius, x + radius, y + height, z + radius);
    }

    /** The material at a place of {@link #region()}. */
    String at(int bx, int by, int bz) {
        int dx = Math.abs(bx - x);
        int dz = Math.abs(bz - z);
        int up = by - y;
        if (up == 0) return "BEDROCK";
        if (up == height) return "BARRIER";
        if (dx == radius || dz == radius) {
            if (up > depth + WALL) return "BARRIER";
            return up == depth + WALL - 1 && (dx == radius ? dz : dx) % 6 == 3 ? "SEA_LANTERN" : look[2];
        }
        if (up < depth) return look[1];
        if (up == depth) return look[0];
        return cover(dx, dz) >= up - depth ? look[2] : "AIR";
    }

    /** How high a wall to hide behind is here; the same on both sides. */
    private int cover(int dx, int dz) {
        if (kind != DuelKit.Ground.COVER) return 0;
        if (dx <= 1 && dz <= 3) return 3;
        if (dx == 8 && dz >= 5 && dz <= 8) return 2;
        if (dx == 13 && dz <= 1 || dx == 15 && dz >= 11 && dz <= 13) return 2;
        return dx <= 2 && dz >= 13 && dz <= 14 ? 3 : 0;
    }

    /** Inside the walls and above the lowest layer: blocks may be put here. */
    boolean open(int bx, int by, int bz) {
        return kind == DuelKit.Ground.LAND && Math.abs(bx - x) < radius && Math.abs(bz - z) < radius && by > y && by < y + height - 3;
    }

    void setUp(Arena a, String world) {
        Region r = region();
        a.world = world;
        a.cornerA = new int[] {r.x1(), r.y1(), r.z1()};
        a.cornerB = new int[] {r.x2(), r.y2(), r.z2()};
        int far = kind == DuelKit.Ground.FIELD ? 9 : kind == DuelKit.Ground.COVER ? 18 : 13;
        a.spawns.clear();
        a.spawns.add(new SavedLocation(world, x + 0.5 - far, y + depth + 1, z + 0.5, -90, 0));
        a.spawns.add(new SavedLocation(world, x + 0.5 + far, y + depth + 1, z + 0.5, 90, 0));
        a.watch = new SavedLocation(world, x + 0.5, y + depth + 8, z + 0.5 - 8, 0, 45);
    }
}
