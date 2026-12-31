package com.mcserver.discordbot.game.ops;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import com.mcserver.discordbot.game.util.Msg;
import net.dv8tion.jda.api.utils.data.DataArray;
import net.dv8tion.jda.api.utils.data.DataObject;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Hopper;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * {@code /cubora lag}: watches the server for some seconds and says what the time of a tick goes to. A second thread
 * looks many times a second at what the main thread is doing, but only while a tick runs, and gives each look to the
 * plugin whose code was running, or to a part of Minecraft. The launcher reads the answer as JSON (lag.js).
 */
public final class LagFinder implements Listener {

    static final String HEAD = "Cubora lag: ";
    static final int SECONDS = 10;
    private static final int LOOK_MS = 8;
    /** Fewer creatures and working blocks than this in one chunk are not worth telling. */
    private static final int CROWD = 25;

    /** One crowded chunk. */
    private record Place(String world, int x, int z, int things, String most, int machines, int hoppers) {
        int weight() {
            return things * 2 + machines + hoppers * 2;
        }
    }

    private final Plugin plugin;
    private final UnaryOperator<String> nameOf;
    private boolean running;
    private volatile boolean watching;
    private volatile boolean inTick;
    private final Map<String, Integer> plugins = new HashMap<>();
    private final Map<String, Integer> parts = new HashMap<>();
    private int looks;
    private int ticks;
    private int slow;
    private double sum;
    private double worst;

    public LagFinder(Plugin plugin, UnaryOperator<String> nameOf) {
        this.plugin = plugin;
        this.nameOf = nameOf;
    }

    @EventHandler
    public void onTickStart(ServerTickStartEvent e) {
        inTick = true;
    }

    @EventHandler
    public void onTickEnd(ServerTickEndEvent e) {
        inTick = false;
        ticks++;
        sum += e.getTickDuration();
        worst = Math.max(worst, e.getTickDuration());
        if (e.getTickDuration() > 50) slow++;
    }

    /** Main thread. */
    public void start(CommandSender to, boolean json) {
        if (running) {
            if (json) to.sendMessage(HEAD + DataObject.empty().put("busy", true));
            else Msg.info(to, "Already looking. The answer comes in a few seconds.");
            return;
        }
        running = true;
        plugins.clear();
        parts.clear();
        looks = ticks = slow = 0;
        sum = worst = 0;
        inTick = false;
        Map<String, String> jars = new HashMap<>();
        for (Plugin one : Bukkit.getPluginManager().getPlugins()) {
            String loader = one.getClass().getClassLoader().getName();
            if (loader != null) jars.put(loader, one.getName());
        }
        long cleaning = cleaning();
        long from = System.nanoTime();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Thread main = Thread.currentThread();
        watching = true;
        Thread watcher = new Thread(() -> watch(main, jars), "Cubora-Lag-Finder");
        watcher.setDaemon(true);
        watcher.start();
        if (!json) Msg.info(to, "Watching the server for " + SECONDS + " seconds…");
        // Counted in ticks, so a slow server is watched longer, which it deserves.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            watching = false;
            HandlerList.unregisterAll(this);
            try {
                watcher.join(1000);
                DataObject found = result((System.nanoTime() - from) / 1e9, cleaning() - cleaning);
                if (json) to.sendMessage(HEAD + found);
                else tell(to, found);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                running = false;
            }
        }, SECONDS * 20L);
    }

    private void watch(Thread main, Map<String, String> jars) {
        try {
            while (watching) {
                Thread.sleep(LOOK_MS);
                if (!inTick) continue;
                StackTraceElement[] stack = main.getStackTrace();
                if (!inTick || stack.length == 0) continue; // the tick ended while we looked
                looks++;
                String by = pluginOf(stack, jars);
                if (by != null) plugins.merge(by, 1, Integer::sum);
                else parts.merge(partOf(stack), 1, Integer::sum);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The plugin nearest to what is running right now: the one that asked for it. */
    static String pluginOf(StackTraceElement[] stack, Map<String, String> jars) {
        for (StackTraceElement at : stack) {
            String name = at.getClassLoaderName() == null ? null : jars.get(at.getClassLoaderName());
            if (name != null) return name;
        }
        return null;
    }

    /** From the outside in, since an entity that moves also reads chunks. The names hold on every version from 1.20.1. */
    static String partOf(StackTraceElement[] stack) {
        for (int i = stack.length - 1; i >= 0; i--) {
            String part = partOf(stack[i].getClassName());
            if (part != null) return part;
        }
        return "other";
    }

    private static String partOf(String type) {
        if (type.startsWith("net.minecraft.world.entity.player.") || type.startsWith("net.minecraft.network.") || type.startsWith("net.minecraft.server.network.")) return "players";
        if (type.startsWith("net.minecraft.world.entity.")) return "creatures";
        if (type.startsWith("net.minecraft.world.level.block.entity.")) return "machines";
        if (type.startsWith("net.minecraft.world.level.block.") || type.startsWith("net.minecraft.world.level.redstone.") || type.startsWith("net.minecraft.world.level.material.")) return "blocks";
        if (type.startsWith("net.minecraft.world.level.levelgen.") || type.startsWith("net.minecraft.world.level.chunk.storage.")
                || type.startsWith("ca.spottedleaf.moonrise.patches.chunk_system.") || type.startsWith("io.papermc.paper.chunk.")) return "chunks";
        if (type.startsWith("net.minecraft.world.level.NaturalSpawner") || type.startsWith("net.minecraft.world.level.SpawnerCreature")) return "spawning";
        if (type.startsWith("net.minecraft.commands.")) return "commands";
        return null;
    }

    private static long cleaning() {
        long all = 0;
        for (GarbageCollectorMXBean one : ManagementFactory.getGarbageCollectorMXBeans()) {
            // The parts that run beside the game do not stop it.
            if (!one.getName().contains("Concurrent") && !one.getName().contains("Cycles")) all += Math.max(0, one.getCollectionTime());
        }
        return all;
    }

    private DataObject result(double seconds, long cleaningMs) {
        double average = ticks == 0 ? 0 : sum / ticks;
        Runtime java = Runtime.getRuntime();
        return DataObject.empty()
                .put("version", 1)
                .put("seconds", round(seconds))
                .put("ticks", ticks)
                .put("tps", round(Math.min(20, ticks / Math.max(0.1, seconds))))
                .put("average", round(average))
                .put("worst", round(worst))
                .put("slow", slow)
                .put("players", Bukkit.getOnlinePlayers().size())
                .put("cleaning", cleaningMs)
                .put("memory", Math.round((java.totalMemory() - java.freeMemory()) * 100.0 / java.maxMemory()))
                .put("plugins", shares(plugins, average))
                .put("parts", shares(parts, average))
                .put("places", places());
    }

    private DataArray shares(Map<String, Integer> counted, double average) {
        DataArray out = DataArray.empty();
        counted.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(8).forEach(e -> {
            double share = e.getValue() / (double) Math.max(1, looks);
            if (share >= 0.01) out.add(DataObject.empty().put("name", e.getKey()).put("share", Math.round(share * 100)).put("ms", round(share * average)));
        });
        return out;
    }

    private DataArray places() {
        List<Place> all = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                Map<String, Integer> kinds = new HashMap<>();
                int things = 0;
                for (Entity one : chunk.getEntities()) {
                    if (one instanceof Player) continue;
                    things++;
                    kinds.merge(one.getType().getKey().getKey(), 1, Integer::sum);
                }
                BlockState[] blocks = chunk.getTileEntities(false);
                if (things + blocks.length < CROWD) continue;
                int hoppers = 0;
                for (BlockState one : blocks) if (one instanceof Hopper) hoppers++;
                String most = kinds.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
                all.add(new Place(nameOf.apply(world.getName()), chunk.getX() * 16 + 8, chunk.getZ() * 16 + 8, things, most, blocks.length - hoppers, hoppers));
            }
        }
        all.sort(Comparator.comparingInt(Place::weight).reversed());
        DataArray out = DataArray.empty();
        for (Place p : all.subList(0, Math.min(5, all.size()))) {
            out.add(DataObject.empty().put("world", p.world()).put("x", p.x()).put("z", p.z()).put("things", p.things()).put("most", p.most())
                    .put("machines", p.machines()).put("hoppers", p.hoppers()));
        }
        return out;
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static final Map<String, String> PARTS = Map.of("players", "Players", "creatures", "Creatures and items", "machines", "Hoppers, furnaces and other working blocks",
            "blocks", "Redstone, water and growing plants", "chunks", "Loading and making chunks", "spawning", "Creatures appearing", "commands", "Commands", "other", "The rest of Minecraft");

    private static void tell(CommandSender to, DataObject found) {
        double average = found.getDouble("average");
        Msg.info(to, "A tick takes " + average + " ms of 50 (longest " + found.getDouble("worst") + "), " + found.getDouble("tps") + " ticks per second. "
                + (average < 40 && found.getInt("slow") == 0 ? "The server keeps up." : average < 50 ? "The server has hiccups." : "The server is too slow."));
        for (String kind : List.of("plugins", "parts")) {
            DataArray list = found.getArray(kind);
            for (int i = 0; i < Math.min(4, list.length()); i++) {
                DataObject one = list.getObject(i);
                String name = one.getString("name");
                Msg.raw(to, "§8- §f" + (kind.equals("plugins") ? "Plugin " + name : PARTS.getOrDefault(name, name)) + "§7: " + one.getDouble("ms") + " ms, " + one.getInt("share") + "%");
            }
        }
        DataArray places = found.getArray("places");
        for (int i = 0; i < Math.min(3, places.length()); i++) {
            DataObject p = places.getObject(i);
            Msg.raw(to, "§8- §7Crowded: §f" + p.getString("world") + " " + p.getInt("x") + " / " + p.getInt("z") + "§7: " + p.getInt("things") + " creatures and items"
                    + (p.getString("most").isEmpty() ? "" : " (mostly " + p.getString("most") + ")") + ", " + p.getInt("hoppers") + " hoppers, " + p.getInt("machines") + " other working blocks");
        }
    }
}
