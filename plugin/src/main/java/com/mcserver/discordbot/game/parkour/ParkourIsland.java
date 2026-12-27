package com.mcserver.discordbot.game.parkour;

import java.util.LinkedHashMap;
import java.util.Map;

/** The small island every player of the parkour world starts from, around its middle. Pure. */
final class ParkourIsland {

    static final int RADIUS = 5;
    /** Blocks between two islands: the fields of two courses do not touch. */
    static final int APART = 64;
    /** The height of the grass. */
    static final int Y = 100;
    static final int DEEP = 5;

    record Spot(int x, int y, int z) { }

    private ParkourIsland() { }

    /** Where an island stands: 0 in the middle, then in turns to both sides. */
    static int x(int lane) {
        return (lane % 2 == 0 ? lane / 2 : -(lane + 1) / 2) * APART;
    }

    /** What is not air. {@code y} 0 is the grass; the first jump goes from the front, at z = {@link #RADIUS}. */
    static Map<Spot, String> blocks() {
        Map<Spot, String> out = new LinkedHashMap<>();
        for (int down = 0; down <= DEEP; down++) {
            double r = down == 0 ? RADIUS - 0.4 : RADIUS - 0.4 - down * 0.8;
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    if (Math.hypot(x, z) <= r) out.put(new Spot(x, -down, z), down == 0 ? "GRASS_BLOCK" : down < 3 ? "DIRT" : "STONE");
                }
            }
        }
        // A path to the front.
        for (int z = -1; z <= RADIUS; z++) {
            out.put(new Spot(0, 0, z), z == RADIUS ? "GOLD_BLOCK" : "SMOOTH_QUARTZ");
            if (z < RADIUS) for (int x : new int[] {-1, 1}) out.put(new Spot(x, 0, z), "SMOOTH_QUARTZ");
        }
        // A tree at the back, lanterns at the front.
        for (int y = 1; y <= 4; y++) out.put(new Spot(-2, y, -3), "CHERRY_LOG");
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 4; y <= 6; y++) {
                    if (Math.abs(x) + Math.abs(z) + (y - 4) <= 3) out.putIfAbsent(new Spot(x - 2, y, z - 3), "CHERRY_LEAVES");
                }
            }
        }
        for (int x : new int[] {-3, 3}) {
            out.put(new Spot(x, 1, 3), "STONE_BRICK_WALL");
            out.put(new Spot(x, 2, 3), "LANTERN");
        }
        out.put(new Spot(3, 1, -2), "FLOWERING_AZALEA");
        out.put(new Spot(-4, 1, 0), "AZALEA");
        return out;
    }
}
