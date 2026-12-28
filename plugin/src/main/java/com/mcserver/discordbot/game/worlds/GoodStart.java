package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.teleport.SafeLocation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.generator.structure.Structure;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.StructureSearchResult;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Finds a new world a good place to begin: open, even ground next to a village on the plains, or else on any plains.
 * Minecraft itself may start on top of a tree, in a gorge or in a snowy forest. Main thread; it makes some land.
 */
public final class GoodStart {

    private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
    /** Villages stand at most one in 34 by 34 chunks, and the search counts such squares. */
    private static final int VILLAGE_SEARCH = 6;
    private static final int PLAINS_SEARCH = 3000;
    /** From the middle of a village: outside its houses, but with them in sight. */
    private static final int BESIDE = 48;
    private static final int NEAR = 112;
    private static final int OPEN_SEARCH = 240;
    /** As even as a place has to be. */
    private static final int EVEN = 6;

    private GoodStart() { }

    /** The server's own first world, before anybody ever joined. A seed somebody chose keeps its own start. */
    public static void firstWorld(Plugin plugin) {
        World w = Bukkit.getWorlds().get(0);
        if (w.getGameTime() > 200 || w.getGenerator() != null || Bukkit.getOfflinePlayers().length > 0) return;
        find(w, seed().isEmpty());
        Location at = w.getSpawnLocation();
        plugin.getLogger().info("The new world starts at " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ() + ".");
    }

    private static String seed() {
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(Path.of("server.properties"), StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return "";
        }
        return p.getProperty("level-seed", "").strip();
    }

    /** @param far whether the start may move to another part of the map */
    static void find(World w, boolean far) {
        Location start = w.getSpawnLocation();
        Location village = far ? village(w, start) : null;
        Location at = village == null ? null : even(w, village, BESIDE, NEAR);
        if (at == null && far) {
            Location plains = plains(w, start);
            if (plains != null) at = even(w, plains, 0, OPEN_SEARCH);
        }
        if (at == null) at = even(w, start, 0, OPEN_SEARCH);
        if (at != null) w.setSpawnLocation(at);
    }

    private static Location village(World w, Location from) {
        try {
            StructureSearchResult found = w.locateNearestStructure(from, Structure.VILLAGE_PLAINS, VILLAGE_SEARCH, false);
            return found == null ? null : found.getLocation();
        } catch (RuntimeException | LinkageError e) {
            return null; // a world without villages
        }
    }

    private static Location plains(World w, Location from) {
        try {
            return w.locateNearestBiome(from, Biome.PLAINS, PLAINS_SEARCH);
        } catch (LinkageError e) {
            return newer(w, from); // this way of asking is gone from newer versions
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The same question for Minecraft 1.21 and later, which the oldest version we build for does not know. */
    private static Location newer(World w, Location from) {
        try {
            Object found = World.class.getMethod("locateNearestBiome", Location.class, int.class, Biome[].class).invoke(w, from, PLAINS_SEARCH, new Biome[] {Biome.PLAINS});
            return found == null ? null : (Location) Class.forName("org.bukkit.util.BiomeSearchResult").getMethod("getLocation").invoke(found);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    /** The most even place between two distances of a point, the nearer the better; null when there is only sea. */
    private static Location even(World w, Location at, int from, int to) {
        Location best = null;
        int least = Integer.MAX_VALUE;
        for (int far = from; far <= to && least > EVEN; far += far < 60 ? 12 : 30) {
            for (int[] way : WAYS) {
                Location there = ground(w, at.getBlockX() + way[0] * far, at.getBlockZ() + way[1] * far);
                int rough = there == null ? Integer.MAX_VALUE : rough(w, there);
                if (rough >= least) continue;
                least = rough;
                best = there;
                if (least == 0) return best;
            }
        }
        return best;
    }

    /** How uneven it is around a place: 0 on a meadow, more for each step, tree and bit of water near by. */
    private static int rough(World w, Location at) {
        int out = 0;
        for (int[] way : WAYS) {
            for (int far = 3; far <= 6; far += 3) {
                Block top = w.getHighestBlockAt(at.getBlockX() + way[0] * far, at.getBlockZ() + way[1] * far);
                int step = Math.abs(top.getY() + 1 - at.getBlockY());
                out += (step <= 1 ? 0 : Math.min(step, 10)) + (sea(top) ? 10 : 0);
            }
        }
        return out;
    }

    /** Water, also when it is frozen. */
    private static boolean sea(Block b) {
        return b.isLiquid() || Tag.ICE.isTagged(b.getType());
    }

    /** Where one stands on the earth here, below any tree, or null at sea. */
    private static Location ground(World w, int x, int z) {
        Block b = w.getHighestBlockAt(x, z);
        while (b.getY() > w.getMinHeight() && (Tag.LEAVES.isTagged(b.getType()) || Tag.LOGS.isTagged(b.getType()) || b.getType().name().contains("MUSHROOM") || b.isPassable() && !b.isLiquid())) b = b.getRelative(0, -1, 0);
        if (sea(b)) return null;
        Location there = b.getLocation().add(0.5, 1, 0.5);
        return SafeLocation.isSafe(there) ? there : null;
    }
}
