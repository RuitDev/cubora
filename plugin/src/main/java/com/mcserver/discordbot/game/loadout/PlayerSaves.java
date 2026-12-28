package com.mcserver.discordbot.game.loadout;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * What players keep for themselves, as short texts: how the hotbar of a kit is sorted, and kits of their own. Those of
 * who is online are at hand; the rest is in the database. Main thread, except where a method says otherwise.
 */
public final class PlayerSaves implements Listener {

    /** Someone's best in one of the games Cubora builds. */
    public record Best(UUID uuid, String name, long value) { }

    /** What a key and a value may look like, also when they come from another server. */
    private static final Pattern KEY = Pattern.compile("(layout\\.[a-z0-9_]{1,32}|kit\\.[1-3]|own)");
    private static final Pattern VALUE = Pattern.compile("[a-z0-9_.#=;*: ]{0,4000}");

    private final Plugin plugin;
    private final Database db;
    private final Map<UUID, Map<String, String>> online = new HashMap<>();

    public PlayerSaves(Plugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
        for (Player p : Bukkit.getOnlinePlayers()) load(p.getUniqueId());
    }

    public static boolean valid(String key, String value) {
        return KEY.matcher(key).matches() && VALUE.matcher(value).matches();
    }

    /** Blocking. */
    public Map<String, String> read(UUID player) {
        Map<String, String> out = new TreeMap<>();
        db.query("SELECT key, value FROM mc_player_saves WHERE uuid = ?", r -> out.put(r.getString(1), r.getString(2)), player.toString());
        return out;
    }

    /** Reads them again, after they were changed in the database. */
    public void load(UUID player) {
        Tasks.db(plugin, db, () -> read(player), all -> {
            if (all != null && Bukkit.getPlayer(player) != null) online.put(player, new HashMap<>(all));
        });
    }

    /** Null when there is none. */
    public String get(UUID player, String key) {
        return online.getOrDefault(player, Map.of()).get(key);
    }

    /** @param value null to forget it */
    public void put(UUID player, String key, String value) {
        Map<String, String> mine = online.computeIfAbsent(player, u -> new HashMap<>());
        if (value == null) mine.remove(key);
        else mine.put(key, value);
        db.async(() -> write(player, key, value));
    }

    /** Blocking. */
    public void write(UUID player, String key, String value) {
        if (value == null) db.update("DELETE FROM mc_player_saves WHERE uuid = ? AND key = ?", player.toString(), key);
        else db.update("INSERT INTO mc_player_saves(uuid, key, value) VALUES (?,?,?) ON CONFLICT(uuid, key) DO UPDATE SET value = excluded.value", player.toString(), key, value);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        online.remove(e.getPlayer().getUniqueId());
    }

    // ---- records

    /** @param low the lowest is the best, as with times */
    public void top(String game, boolean low, int count, Consumer<List<Best>> then) {
        Tasks.db(plugin, db, () -> db.query("SELECT uuid, name, value FROM mc_play_records WHERE game = ? ORDER BY value " + (low ? "ASC" : "DESC") + ", set_at LIMIT ?",
                r -> new Best(UUID.fromString(r.getString(1)), r.getString(2), r.getLong(3)), game, count), then::accept);
    }

    /** Keeps the better one. {@code then} hears the player's best from before, or null. */
    public void record(String game, UUID player, String name, long value, boolean low, Consumer<Long> then) {
        Tasks.db(plugin, db, () -> {
            Long before = db.queryOne("SELECT value FROM mc_play_records WHERE game = ? AND uuid = ?", r -> r.getLong(1), game, player.toString());
            if (before == null || (low ? value < before : value > before)) {
                db.update("INSERT INTO mc_play_records(game, uuid, name, value, set_at) VALUES (?,?,?,?,?) ON CONFLICT(game, uuid) DO UPDATE"
                        + " SET name = excluded.name, value = excluded.value, set_at = excluded.set_at", game, player.toString(), name, value, Instant.now().getEpochSecond());
            }
            return new Long[] {before};
        }, answer -> then.accept(answer == null ? null : answer[0]));
    }

    /** Adds to a number that only grows. */
    public void count(String game, UUID player, String name, int more) {
        db.async(() -> db.update("INSERT INTO mc_play_records(game, uuid, name, value, set_at) VALUES (?,?,?,?,?) ON CONFLICT(game, uuid) DO UPDATE"
                + " SET name = excluded.name, value = value + excluded.value, set_at = excluded.set_at", game, player.toString(), name, more, Instant.now().getEpochSecond()));
    }
}
