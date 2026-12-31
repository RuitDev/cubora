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
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Finds a new world a good place to begin: open, even ground in one of several kinds of land, by chance, and plains
 * with a village when that land is too far away.
 * Minecraft itself may start on top of a tree, in a gorge or in a snowy forest. Main thread; it makes some land.
 */
public final class GoodStart {

    private static final int[][] WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
    /** Villages stand at most one in 34 by 34 chunks, and the search counts such squares. */
    private static final int VILLAGE_SEARCH = 6;
    private static final int LAND_SEARCH = 3000;
    private static final int LAND_STEP = 64;
    /** Above the caves, which have biomes of their own. */
    private static final int LAND_HEIGHT = 80;
    /** The server stands still meanwhile, and stops itself after a minute. */
    private static final long LAND_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final long ALL_NANOS = TimeUnit.SECONDS.toNanos(12);
    /** From the middle of a village: outside its houses, but with them in sight. */
    private static final int BESIDE = 48;
    private static final int NEAR = 112;
    private static final int OPEN_SEARCH = 240;
    /** As even as a place has to be. */
    private static final int EVEN = 6;

    /** A kind of land to begin in: next to a village of its own, or in it anywhere. */
    private record Land(Structure village, String biome) { }

    /** Names, because which of them exist goes by the version. */
    private static final List<String> LANDS = List.of("CHERRY_GROVE", "MEADOW", "BEACH", "FLOWER_FOREST", "SUNFLOWER_PLAINS", "SAVANNA", "FOREST", "BIRCH_FOREST", "TAIGA");

    private GoodStart() { }

    private static Land any() {
        ThreadLocalRandom chance = ThreadLocalRandom.current();
        return switch (chance.nextInt(6)) {
            case 0 -> new Land(Structure.VILLAGE_PLAINS, null);
            case 1 -> new Land(Structure.VILLAGE_SAVANNA, null);
            case 2 -> new Land(Structure.VILLAGE_TAIGA, null);
            default -> new Land(null, LANDS.get(chance.nextInt(LANDS.size())));
        };
    }

    private static Biome biome(String name) {
        try {
            return (Biome) Biome.class.getField(name).get(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            return Biome.PLAINS;
        }
    }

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
        long until = System.nanoTime() + ALL_NANOS;
        Location start = w.getSpawnLocation();
        Location at = null;
        if (far) {
            Land land = any();
            Location there = land.village() != null ? village(w, start, land.village()) : land(w, start, biome(land.biome()));
            if (there != null) at = even(w, there, land.village() != null ? BESIDE : 0, NEAR, until);
        }
        if (at == null && far && System.nanoTime() < until) {
            Location village = village(w, start, Structure.VILLAGE_PLAINS);
            if (village != null) at = even(w, village, BESIDE, NEAR, until);
        }
        if (at == null && far && System.nanoTime() < until) {
            Location plains = land(w, start, Biome.PLAINS);
            if (plains != null) at = even(w, plains, 0, OPEN_SEARCH, until);
        }
        if (at == null) at = even(w, start, 0, OPEN_SEARCH, until);
        if (at != null) w.setSpawnLocation(at);
    }

    private static Location village(World w, Location from, Structure kind) {
        try {
            StructureSearchResult found = w.locateNearestStructure(from, kind, VILLAGE_SEARCH, false);
            return found == null ? null : found.getLocation();
        } catch (RuntimeException | LinkageError e) {
            return null; // a world without villages
        }
    }

    /**
     * The nearest land of a kind. The server's own search looks at every eighth block at every height, which takes minutes
     * for a rare land; this one looks at the surface, in rings, and gives up in time.
     */
    private static Location land(World w, Location from, Object kind) {
        long until = System.nanoTime() + LAND_NANOS;
        for (int far = 0; far <= LAND_SEARCH; far += LAND_STEP) {
            for (int side = -far; side <= far; side += LAND_STEP) {
                int[][] ring = {{side, -far}, {side, far}, {-far, side}, {far, side}};
                for (int[] way : ring) {
                    int x = from.getBlockX() + way[0];
                    int z = from.getBlockZ() + way[1];
                    if (kind.equals(w.getComputedBiome(x, LAND_HEIGHT, z))) return new Location(w, x, LAND_HEIGHT, z);
                }
                if (System.nanoTime() > until) return null;
            }
        }
        return null;
    }

    /** The most even place between two distances of a point, the nearer the better; null when there is only sea or no time left. */
    private static Location even(World w, Location at, int from, int to, long until) {
        Location best = null;
        int least = Integer.MAX_VALUE;
        for (int far = from; far <= to && least > EVEN; far += far < 60 ? 12 : 30) {
            for (int[] way : WAYS) {
                if (System.nanoTime() > until) return best;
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
