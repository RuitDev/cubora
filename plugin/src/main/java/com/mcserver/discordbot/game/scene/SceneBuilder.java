package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Puts maps into a world, a few milliseconds in every tick, so that nobody notices. Only blocks that differ are
 * touched, so the same job also puts a map back in order after a match. Main thread only.
 */
public final class SceneBuilder {

    private static final long QUIET_NANOS = 12_000_000;
    private static final long EMPTY_NANOS = 30_000_000;

    private final class Job {
        final World world;
        final GameMap map;
        final int x, y, z;
        final GameMap.Box box;
        final Runnable done;
        /** Chunks that are not there yet; the job waits for them. */
        boolean soon;
        final AtomicInteger missing = new AtomicInteger();
        boolean asked;
        int bx, by, bz;

        Job(World world, GameMap map, int x, int y, int z, GameMap.Box box, Runnable done) {
            this.world = world;
            this.map = map;
            this.x = x;
            this.y = y;
            this.z = z;
            this.box = box;
            this.done = done;
            bx = box.x1();
            by = box.y1();
            bz = box.z1();
        }

        void chunks(boolean keep) {
            for (int cx = x + box.x1() >> 4; cx <= x + box.x2() >> 4; cx++) {
                for (int cz = z + box.z1() >> 4; cz <= z + box.z2() >> 4; cz++) {
                    if (!keep) {
                        world.removePluginChunkTicket(cx, cz, plugin);
                        continue;
                    }
                    int ax = cx;
                    int az = cz;
                    missing.incrementAndGet();
                    CompletableFuture<?> chunk = world.getChunkAtAsync(cx, cz);
                    chunk.whenComplete((c, e) -> {
                        if (e == null && plugin.isEnabled()) world.addPluginChunkTicket(ax, az, plugin);
                        missing.decrementAndGet();
                    });
                }
            }
        }

        /** True when it is finished. */
        boolean work(long until) {
            while (true) {
                put();
                if (++bx > box.x2()) {
                    bx = box.x1();
                    if (++bz > box.z2()) {
                        bz = box.z1();
                        if (++by > box.y2()) return true;
                    }
                    if (System.nanoTime() > until) return false;
                }
            }
        }

        void put() {
            String want = map.blocks.at(bx, by, bz);
            Block b = world.getBlockAt(x + bx, y + by, z + bz);
            if (want == null) {
                if (!b.getType().isAir()) b.setType(Material.AIR, false);
                return;
            }
            BlockData data = data(want);
            if (b.getType() != data.getMaterial() || !b.getBlockData().equals(data)) b.setBlockData(data, false);
        }
    }

    private final Plugin plugin;
    private final List<Job> jobs = new ArrayList<>();
    private final Map<String, BlockData> known = new HashMap<>();
    private BukkitTask task;

    public SceneBuilder(Plugin plugin) {
        this.plugin = plugin;
    }

    /** The block a map means by a word. A name this version does not have becomes stone. */
    public BlockData data(String block) {
        return known.computeIfAbsent(block, b -> {
            try {
                return Bukkit.createBlockData("minecraft:" + b);
            } catch (IllegalArgumentException e) {
                return b.contains("leaves") || b.contains("cluster") ? Material.AIR.createBlockData() : Material.STONE.createBlockData();
            }
        });
    }

    /** Everything a map covers. */
    public static GameMap.Box whole(GameMap m) {
        HubCanvas c = m.blocks;
        return new GameMap.Box(c.minX, c.minY, c.minZ, c.minX + c.sizeX - 1, c.minY + c.sizeY - 1, c.minZ + c.sizeZ - 1);
    }

    /** @param box the part of the map to put, as the map counts it @param soon before what waits already */
    public void put(World world, GameMap map, int x, int y, int z, GameMap.Box box, boolean soon, Runnable done) {
        Job job = new Job(world, map, x, y, z, box, done);
        job.soon = soon;
        jobs.add(job);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    private void tick() {
        long until = System.nanoTime() + (Bukkit.getOnlinePlayers().isEmpty() ? EMPTY_NANOS : QUIET_NANOS);
        while (System.nanoTime() < until) {
            Job job = null;
            int near = 0;
            // Where somebody is waiting comes first, then what is urgent, then in the order it was asked for.
            jobs.sort(Comparator.comparing((Job j) -> !j.soon || j.world.getPlayers().isEmpty()).thenComparing(j -> !j.soon).thenComparing(j -> j.world.getPlayers().isEmpty()));
            for (Job j : jobs) {
                // Not every map at once, so the server still has time for the land players walk into.
                if (++near > 2) break;
                if (!j.asked && Bukkit.getWorld(j.world.getUID()) != null) {
                    j.asked = true;
                    j.chunks(true);
                }
                if (j.missing.get() > 0) continue;
                job = j;
                break;
            }
            if (job == null) break;
            if (Bukkit.getWorld(job.world.getUID()) != null) {
                if (!job.work(until)) return;
                job.chunks(false);
            }
            jobs.remove(job);
            job.done.run();
        }
        if (jobs.isEmpty() && task != null) {
            task.cancel();
            task = null;
        }
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
        for (Job j : jobs) if (j.asked && Bukkit.getWorld(j.world.getUID()) != null) j.chunks(false);
        jobs.clear();
    }
}
