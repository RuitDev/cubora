package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.scene.GameMap;
import com.mcserver.discordbot.game.scene.Look;
import com.mcserver.discordbot.game.scene.Maps;

import java.util.BitSet;
import java.util.List;

/** A ready-made map that stands somewhere in the world of the duels, {@code x, y, z} being the middle of its floor. Pure. */
record DuelGround(Maps kind, int slot, GameMap map, int x, int y, int z) {

    static final int Y = 64;
    /** Far enough apart that nobody sees or reaches another match. */
    private static final int APART = 300;
    /** From this slot on they belong to an arena of the lobby each, and duels leave them alone. */
    static final int ARENAS = 40;

    static Maps kind(DuelKit.Ground ground) {
        return switch (ground) {
            case FIELD -> Maps.FIELD;
            case COVER -> Maps.COVER;
            case LAND -> Maps.LAND;
            case RING -> Maps.RING;
        };
    }

    /** The map for a game of the lobby, or null when it needs one of the owner's own. */
    static Maps kind(GameKind game) {
        return switch (game) {
            case FFA -> Maps.RUINS;
            case SUMO -> Maps.RING;
            case SPLEEF -> Maps.SPLEEF;
            case TNTRUN -> Maps.TNTRUN;
            case TEAMFIGHT, TDM, CTF -> Maps.RIVER;
            case DUEL, PARKOUR, HIDESEEK -> null;
        };
    }

    static Look look(Maps kind, int slot) {
        // Water around a bridge and lava in a river: not every look suits every game.
        List<Look> all = switch (kind) {
            case RIVER -> List.of(Look.MEADOW, Look.DESERT, Look.BLOSSOM);
            case SPLEEF -> List.of(Look.FROST);
            case TNTRUN -> List.of(Look.EMBER);
            case LAND -> List.of(Look.MEADOW, Look.ENDER, Look.BLOSSOM);
            default -> List.of(Look.values());
        };
        return all.get(Math.floorMod(slot + (kind == Maps.BRIDGE ? 1 : 0), all.size()));
    }

    static DuelGround of(Maps kind, int slot) {
        return new DuelGround(kind, slot, kind.draw(look(kind, slot), slot + 1), slot * APART, Y, -900 - APART * kind.ordinal());
    }

    /** Changes with the map, so a server knows whether what stands there is still right. */
    String version() {
        return Maps.VERSION + "." + look(kind, slot).name();
    }

    String key() {
        return "scene." + kind + "." + slot;
    }

    /** Blocks may be put here. */
    boolean open(int bx, int by, int bz) {
        return map.open.test(bx - x, by - y, bz - z);
    }

    private SavedLocation at(String world, GameMap.Spot s) {
        return new SavedLocation(world, x + s.x(), y + s.y(), z + s.z(), s.yaw(), 0);
    }

    void setUp(Arena a, String world) {
        GameMap.Box b = map.box;
        a.world = world;
        a.cornerA = new int[] {x + b.x1(), y + b.y1(), z + b.z1()};
        a.cornerB = new int[] {x + b.x2(), y + b.y2(), z + b.z2()};
        a.spawns.clear();
        for (GameMap.Spot s : map.spawns) a.spawns.add(at(world, s));
        if (a.game.teams()) {
            map.red.forEach(s -> a.spawns(Side.RED).add(at(world, s)));
            map.blue.forEach(s -> a.spawns(Side.BLUE).add(at(world, s)));
            if (a.game == GameKind.CTF) {
                a.flags[0] = new int[] {x + map.redFlag[0], y + map.redFlag[1], z + map.redFlag[2]};
                a.flags[1] = new int[] {x + map.blueFlag[0], y + map.blueFlag[1], z + map.blueFlag[2]};
            }
        }
        a.out = map.out == null ? null : y + map.out;
        a.watch = new SavedLocation(world, x + 0.5, y + 9, z - 7.5, 0, 45);
        if (map.floor == null) return;
        Region r = a.region();
        BitSet blocks = new BitSet();
        for (int by = r.y1(); by <= r.y2(); by++) {
            for (int bz = r.z1(); bz <= r.z2(); bz++) {
                for (int bx = r.x1(); bx <= r.x2(); bx++) if (map.floor.equals(map.blocks.at(bx - x, by - y, bz - z))) blocks.set(r.index(bx, by, bz));
            }
        }
        a.floor = new Floor(map.floor.toUpperCase(java.util.Locale.ROOT), r, blocks);
    }
}
