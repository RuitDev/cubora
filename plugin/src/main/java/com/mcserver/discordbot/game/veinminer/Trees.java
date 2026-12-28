package com.mcserver.discordbot.game.veinminer;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tells a grown tree from a building. A tree has leaves that grew there (those a player puts down never decay) and its
 * trunk stands on earth; a log wall or a log cabin has neither.
 */
final class Trees {

    /** Leaves that must touch the logs. A log house with a tree beside it touches fewer. */
    static final int LEAVES = 5;
    /** Logs this far to the side of the first belong to something else. */
    private static final int WIDE = 8;
    /** The lowest logs may be gone already, cut by hand. */
    private static final int GAP = 4;

    private Trees() { }

    /** @param logs from the ground up @param feet the logs that stand on earth */
    record Tree(List<Block> logs, List<Block> feet) { }

    static boolean isLog(String material) {
        return material.endsWith("_LOG") && !material.startsWith("STRIPPED_") || material.equals("CRIMSON_STEM") || material.equals("WARPED_STEM");
    }

    /** What grows this wood, or null. */
    static String sapling(String log) {
        return switch (log) {
            case "MANGROVE_LOG" -> "MANGROVE_PROPAGULE";
            case "CRIMSON_STEM" -> "CRIMSON_FUNGUS";
            case "WARPED_STEM" -> "WARPED_FUNGUS";
            default -> isLog(log) ? log.substring(0, log.length() - "_LOG".length()) + "_SAPLING" : null;
        };
    }

    /** How many of the feet get a sapling: four in a square where the trunk was that thick, otherwise one. */
    static int saplings(String log, int feet) {
        return feet >= 4 ? 4 : log.equals("DARK_OAK_LOG") || log.equals("PALE_OAK_LOG") ? feet : Math.min(1, feet);
    }

    /** The tree this log is part of, or null when it is none. */
    static Tree of(Block first, int max) {
        Material type = first.getType();
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>(Set.of(first));
        Set<Block> leaves = new HashSet<>();
        ArrayDeque<Block> open = new ArrayDeque<>(Set.of(first));
        while (!open.isEmpty() && logs.size() < max) {
            Block at = open.poll();
            logs.add(at);
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                Block next = at.getRelative(x, y, z);
                if (next.getType() == type) {
                    if (Math.abs(next.getX() - first.getX()) <= WIDE && Math.abs(next.getZ() - first.getZ()) <= WIDE && seen.add(next)) open.add(next);
                } else if (grown(next, type)) leaves.add(next);
            }
        }
        if (leaves.size() < LEAVES) return null;
        logs.sort(Comparator.comparingInt(Block::getY));
        List<Block> feet = new ArrayList<>();
        for (Block log : logs) if (log.getY() == logs.get(0).getY() && earth(log.getRelative(0, -1, 0).getType())) feet.add(log);
        return feet.isEmpty() && !hangs(logs.get(0)) ? null : new Tree(logs, feet);
    }

    /** The trunk was cut below this log: only air, then earth. */
    private static boolean hangs(Block lowest) {
        for (int i = 1; i <= GAP; i++) {
            Block below = lowest.getRelative(0, -i, 0);
            if (earth(below.getType())) return true;
            if (!below.isPassable()) return false;
        }
        return false;
    }

    private static boolean grown(Block b, Material log) {
        if (log == Material.CRIMSON_STEM) return b.getType() == Material.NETHER_WART_BLOCK;
        if (log == Material.WARPED_STEM) return b.getType() == Material.WARPED_WART_BLOCK;
        return b.getBlockData() instanceof Leaves l && !l.isPersistent();
    }

    private static boolean earth(Material m) {
        return Tag.DIRT.isTagged(m) || Tag.NYLIUM.isTagged(m) || m == Material.MANGROVE_ROOTS || m == Material.MUDDY_MANGROVE_ROOTS || m == Material.CLAY;
    }
}
