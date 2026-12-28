package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.hub.HubStore;
import com.mcserver.discordbot.game.scene.Maps;
import com.mcserver.discordbot.game.scene.SceneBuilder;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * The ready-made maps in the world of the duels: builds them once, hands out one that is free, and puts back what a
 * match changed. Which of them stand is kept, so nothing is built twice. Main thread only.
 */
final class Grounds {

    private final Plugin plugin;
    private final Database db;
    private final HubStore store;
    private final SceneBuilder builder;
    private final Map<String, DuelGround> drawn = new HashMap<>();
    /** What stands, by {@link DuelGround#key()}, with its version. */
    private final Map<String, String> built = new HashMap<>();
    private final Map<Maps, Set<Integer>> taken = new EnumMap<>(Maps.class);

    Grounds(Plugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
        this.store = new HubStore(db);
        this.builder = new SceneBuilder(plugin);
    }

    /** Blocking, while the module starts. */
    void start() {
        built.clear();
        built.putAll(store.scenes());
    }

    void stop() {
        builder.stop();
        taken.clear();
        drawn.clear();
    }

    private Set<Integer> taken(Maps kind) {
        return taken.computeIfAbsent(kind, k -> new HashSet<>());
    }

    private static String key(Maps kind, int slot) {
        return "scene." + kind + "." + slot;
    }

    /** A free map for a match; {@code then} hears it when it stands. {@link #release} has to follow. */
    void take(World world, Maps kind, Consumer<DuelGround> then) {
        Set<Integer> used = taken(kind);
        List<Integer> ready = new ArrayList<>();
        for (int n = 0; n < DuelGround.ARENAS; n++) if (!used.contains(n) && built.containsKey(key(kind, n))) ready.add(n);
        int slot = 0;
        if (!ready.isEmpty()) slot = ready.get(ThreadLocalRandom.current().nextInt(ready.size()));
        else while (used.contains(slot)) slot++;
        used.add(slot);
        need(world, kind, slot, true, then);
    }

    /** Whether the next {@link #take} has to build first. */
    boolean waits(Maps kind) {
        for (int n = 0; n < DuelGround.ARENAS; n++) if (!taken(kind).contains(n) && built.containsKey(key(kind, n))) return false;
        return true;
    }

    /** Builds this map unless it stands already. */
    void need(World world, Maps kind, int slot, boolean soon, Consumer<DuelGround> then) {
        String key = key(kind, slot);
        DuelGround there = drawn.get(key);
        if (there != null) {
            stand(world, there, soon, then);
            return;
        }
        // Drawing takes a moment, so it is not done on the main thread.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            DuelGround g = DuelGround.of(kind, slot);
            Tasks.sync(plugin, () -> {
                drawn.put(key, g);
                stand(world, g, soon, then);
            });
        });
    }

    private void stand(World world, DuelGround g, boolean soon, Consumer<DuelGround> then) {
        if (g.version().equals(built.get(g.key()))) then.accept(g);
        else put(world, g, SceneBuilder.whole(g.map()), soon, () -> then.accept(g));
    }

    private void put(World world, DuelGround g, com.mcserver.discordbot.game.scene.GameMap.Box box, boolean soon, Runnable then) {
        builder.put(world, g.map(), g.x(), g.y(), g.z(), box, soon, () -> {
            built.put(g.key(), g.version());
            db.async(() -> store.put(g.key(), g.version()));
            then.run();
        });
    }

    /** Players are about to change it. After a crash it is built again. */
    void spoil(DuelGround g) {
        built.remove(g.key());
        db.async(() -> store.remove(g.key()));
    }

    /** The game has put it back by itself. */
    void whole(DuelGround g) {
        built.put(g.key(), g.version());
        db.async(() -> store.put(g.key(), g.version()));
    }

    /** The match is over. A map that was changed is put back first. */
    void release(World world, DuelGround g) {
        if (built.containsKey(g.key())) taken(g.kind()).remove(g.slot());
        else put(world, g, g.map().box, true, () -> taken(g.kind()).remove(g.slot()));
    }

    /** Builds one more of each kind that duels are fought on while there is time, so that nobody has to wait later. */
    void prepare(World world, int slot) {
        for (Maps kind : List.of(Maps.FIELD, Maps.LAND, Maps.COVER, Maps.BRIDGE, Maps.RING)) need(world, kind, slot, false, g -> { });
    }
}
