package com.mcserver.discordbot.game;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Whose money, homes and waiting items a piece of work is about. Every game world has its own, so what somebody earns
 * in one can't be spent in another. The stores ask here at the moment they read or write: a player counts for the
 * world they are in, and who is in the lobby, in a match or offline counts for the {@link #home} world.
 *
 * <p>What belongs to a world by itself (a listing, a bounty, a chest shop) is handled {@link #in} that world, wherever
 * its people are. While there is only one world everything is in {@link #MAIN}. Thread-safe.
 */
public final class Realm {

    /** The server's first world, and the only one while the worlds module is off. */
    public static final String MAIN = "survival";

    private static final Map<UUID, String> PLAYERS = new ConcurrentHashMap<>();
    private static final ThreadLocal<String> INSIDE = new ThreadLocal<>();
    /**
     * Where players were when the database thread's current job was handed in. Moves go through the same queue as the
     * jobs, so what somebody bought just before a portal is still paid in the world they bought it in.
     */
    private static final ThreadLocal<Map<UUID, String>> SETTLED = new ThreadLocal<>();
    private static final List<Consumer<UUID>> MOVED = new CopyOnWriteArrayList<>();
    private static volatile Map<String, String> worlds = Map.of();
    private static volatile Map<String, String> names = Map.of();
    private static volatile String home = MAIN;
    private static volatile Consumer<Runnable> queue;

    private Realm() { }

    // ---- asking

    /** Where this player's money and homes are right now, or the world of {@link #in}. */
    public static String of(UUID player) {
        String inside = INSIDE.get();
        return inside != null ? inside : at(player);
    }

    /** Where the player is, also inside {@link #in}. */
    public static String at(UUID player) {
        Map<UUID, String> settled = SETTLED.get();
        return (settled != null ? settled : PLAYERS).getOrDefault(player, home);
    }

    /** The world of {@link #in}, or else the one that stands for the whole server. */
    public static String here() {
        String inside = INSIDE.get();
        return inside != null ? inside : home;
    }

    /** The world that stands for the whole server: its first one where money is used. */
    public static String home() {
        return home;
    }

    /** The world this person looks at: a player's own, and the server's for the console. */
    public static String of(CommandSender who) {
        return who instanceof Player p ? of(p.getUniqueId()) : here();
    }

    /** The realm of a server world, such as the Nether of a game world. */
    public static String ofWorld(String world) {
        return worlds.getOrDefault(world, home);
    }

    /** What players call the world, or null while there is only one. */
    public static String name(String realm) {
        return names.size() < 2 ? null : names.get(realm);
    }

    /** " in World" for the end of a sentence, or nothing while there is only one. */
    public static String label(String realm) {
        String name = name(realm);
        return name == null ? "" : " in " + name;
    }

    /** The world with this id or name, or null. */
    public static String find(String text) {
        for (Map.Entry<String, String> e : names.entrySet()) {
            if (e.getKey().replaceFirst("#.*", "").equalsIgnoreCase(text) || e.getValue().equalsIgnoreCase(text)) return e.getKey();
        }
        return null;
    }

    /** Every open world, by realm, with its name. */
    public static Map<String, String> all() {
        return names;
    }

    // ---- working in one world

    /** The same work, for another thread: it stays in the world this was called {@link #in}. */
    public static <T> Supplier<T> kept(Supplier<T> work) {
        String inside = INSIDE.get();
        return inside == null ? work : () -> in(inside, work);
    }

    public static <T> T in(String realm, Supplier<T> work) {
        String before = INSIDE.get();
        INSIDE.set(realm);
        try {
            return work.get();
        } finally {
            if (before == null) INSIDE.remove();
            else INSIDE.set(before);
        }
    }

    public static void run(String realm, Runnable work) {
        in(realm, () -> {
            work.run();
            return null;
        });
    }

    /** @param database runs jobs one after another on the thread that uses the stores */
    public static void via(Consumer<Runnable> database) {
        queue = database;
    }

    private static void settle(UUID player, String now) {
        Consumer<Runnable> database = queue;
        if (database == null) return;
        database.accept(() -> {
            Map<UUID, String> settled = SETTLED.get();
            if (settled == null) SETTLED.set(settled = new java.util.HashMap<>(PLAYERS));
            if (now == null) settled.remove(player);
            else settled.put(player, now);
        });
    }

    // ---- kept up to date by the worlds module, on the main thread

    /** @param worldRealms the realm of every server world @param worldNames what players call each realm */
    public static void set(Map<String, String> worldRealms, Map<String, String> worldNames, String standsForAll) {
        worlds = Map.copyOf(worldRealms);
        names = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(worldNames));
        home = standsForAll;
    }

    /** Back to one world for everything. */
    public static void reset() {
        set(Map.of(), Map.of(), MAIN);
        for (UUID player : List.copyOf(PLAYERS.keySet())) {
            PLAYERS.remove(player);
            settle(player, null);
            moved(player);
        }
    }

    /** The player stands in this server world now. */
    public static void move(UUID player, String world) {
        String now = worlds.getOrDefault(world, home);
        String before = PLAYERS.put(player, now);
        if (now.equals(before)) return;
        settle(player, now);
        if (before != null && !before.equals(now)) moved(player);
    }

    public static void leave(UUID player) {
        PLAYERS.remove(player);
        settle(player, null);
    }

    /** @param then called on the main thread when an online player's world changed */
    public static void onMove(Consumer<UUID> then) {
        MOVED.add(then);
    }

    /** The plugin stops. */
    public static void forget() {
        MOVED.clear();
        queue = null;
        PLAYERS.clear();
        set(Map.of(), Map.of(), MAIN);
    }

    private static void moved(UUID player) {
        for (Consumer<UUID> then : MOVED) then.accept(player);
    }
}
