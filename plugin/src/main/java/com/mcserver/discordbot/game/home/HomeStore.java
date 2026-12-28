package com.mcserver.discordbot.game.home;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.OldName;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Homes per player and world ({@link Realm}): the homes of the world a player is in are the ones they have. Online players' homes live in a memory cache (loaded on join, dropped on quit),
 * so commands on the Bukkit main thread never wait for the disk; every change is written through
 * {@link Database#async}. Home names are case-insensitive but keep the case they were created with.
 */
public class HomeStore {

    private final Database db;
    private final Map<UUID, Map<String, SavedLocation>> cache = new ConcurrentHashMap<>();
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    /** Of which world a player's homes should be in the cache: set by {@link #loadAsync}, cleared by {@link #unload}. */
    private final Map<UUID, String> wanted = new ConcurrentHashMap<>();

    public HomeStore(Database db) {
        this.db = db;
    }

    private Map<String, SavedLocation> read(UUID uuid, String realm) {
        Map<String, SavedLocation> homes = new LinkedHashMap<>();
        db.query("SELECT name, world, x, y, z, yaw, pitch FROM homes WHERE uuid = ? AND realm = ? ORDER BY created_at, rowid",
                row -> {
                    homes.put(row.getString(1), new SavedLocation(row.getString(2), row.getDouble(3), row.getDouble(4),
                            row.getDouble(5), (float) row.getDouble(6), (float) row.getDouble(7)));
                    return null;
                }, uuid.toString(), realm);
        return homes;
    }

    private void publish(UUID uuid, Map<String, SavedLocation> homes) {
        cache.put(uuid, Collections.synchronizedMap(homes));
        loaded.add(uuid);
    }

    /** Disk read and publish - call off the main thread. Always publishes; use {@link #loadAsync} for joins. */
    public void load(UUID uuid) {
        String realm = Realm.of(uuid);
        wanted.put(uuid, realm);
        publish(uuid, read(uuid, realm));
    }

    /**
     * Loads in the background. If the player quits (or the module stops) before the read finishes, the result is
     * dropped, so a late load can never leave a stale entry for an offline player.
     */
    public void loadAsync(UUID uuid) {
        String realm = Realm.at(uuid);
        wanted.put(uuid, realm);
        db.async(() -> {
            Map<String, SavedLocation> homes = read(uuid, realm);
            if (!realm.equals(wanted.get(uuid))) return;
            publish(uuid, homes);
            // unload() may have run between the check and the publish; undo so nothing stays behind.
            if (!realm.equals(wanted.get(uuid))) {
                cache.remove(uuid);
                loaded.remove(uuid);
            }
        });
    }

    public void unload(UUID uuid) {
        wanted.remove(uuid);
        cache.remove(uuid);
        loaded.remove(uuid);
    }

    /** The player is in another world now. */
    public void reload(UUID uuid) {
        if (!wanted.containsKey(uuid)) return;
        unload(uuid);
        loadAsync(uuid);
    }

    public boolean isLoaded(UUID uuid) {
        return loaded.contains(uuid);
    }

    /** Names in creation order. Empty if the player's homes are not loaded yet. */
    public List<String> names(UUID uuid) {
        Map<String, SavedLocation> homes = cache.get(uuid);
        if (homes == null) return List.of();
        synchronized (homes) {
            return List.copyOf(homes.keySet());
        }
    }

    public int count(UUID uuid) {
        return names(uuid).size();
    }

    /** Case-insensitive lookup; returns null if absent. */
    public SavedLocation get(UUID uuid, String name) {
        String key = findKey(uuid, name);
        Map<String, SavedLocation> homes = cache.get(uuid);
        if (key == null || homes == null) return null;
        return homes.get(key);
    }

    /** The stored spelling of a home name, or null. */
    public String findKey(UUID uuid, String name) {
        Map<String, SavedLocation> homes = cache.get(uuid);
        if (homes == null) return null;
        synchronized (homes) {
            for (String key : homes.keySet()) {
                if (key.equalsIgnoreCase(name)) return key;
            }
        }
        return null;
    }

    /**
     * Creates or moves a home. Limits are the caller's job. The database is always written; the cache is only
     * touched for a player whose homes are loaded (a half-filled cache would look like "all their homes").
     */
    public void set(UUID uuid, String name, SavedLocation where) {
        Map<String, SavedLocation> homes = cache.get(uuid);
        String existing = findKey(uuid, name);
        String key = existing != null ? existing : name;
        if (homes != null) homes.put(key, where);
        long now = Instant.now().getEpochSecond();
        String realm = Realm.at(uuid);
        db.async(() -> db.update("INSERT INTO homes(uuid, realm, name, world, x, y, z, yaw, pitch, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(uuid, realm, name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y,"
                        + " z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch",
                uuid.toString(), realm, key, where.world(), where.x(), where.y(), where.z(), where.yaw(), where.pitch(), now));
    }

    public boolean delete(UUID uuid, String name) {
        String key = findKey(uuid, name);
        Map<String, SavedLocation> homes = cache.get(uuid);
        if (key == null || homes == null) return false;
        homes.remove(key);
        String stored = key;
        String realm = Realm.at(uuid);
        db.async(() -> db.update("DELETE FROM homes WHERE uuid = ? AND realm = ? AND name = ? COLLATE NOCASE", uuid.toString(), realm, stored));
        return true;
    }

    /** Returns false when {@code from} does not exist or {@code to} is already taken by another home. */
    public boolean rename(UUID uuid, String from, String to) {
        String key = findKey(uuid, from);
        if (key == null) return false;
        String clash = findKey(uuid, to);
        if (clash != null && !clash.equalsIgnoreCase(key)) return false;
        Map<String, SavedLocation> homes = cache.get(uuid);
        if (homes == null) return false;
        synchronized (homes) {
            // Rebuild to keep the original order of the list.
            Map<String, SavedLocation> rebuilt = new LinkedHashMap<>();
            for (Map.Entry<String, SavedLocation> e : homes.entrySet()) {
                rebuilt.put(e.getKey().equals(key) ? to : e.getKey(), e.getValue());
            }
            homes.clear();
            homes.putAll(rebuilt);
        }
        String realm = Realm.at(uuid);
        db.async(() -> db.update("UPDATE homes SET name = ? WHERE uuid = ? AND realm = ? AND name = ? COLLATE NOCASE", to, uuid.toString(), realm, key));
        return true;
    }

    /**
     * The highest limit the player is entitled to: the config default, or the biggest {@code cubora.homes.<n>}
     * permission they hold. {@code unlimited} (a {@code cubora.homes.unlimited} holder) returns -1, and so does a
     * {@code defaultLimit} of -1 (a rank with {@code homes: unlimited}).
     */
    public static int resolveLimit(int defaultLimit, boolean unlimited, Iterable<String> permissionsHeld) {
        if (unlimited || defaultLimit < 0) return -1;
        int best = defaultLimit;
        for (String node : permissionsHeld) {
            String lower = OldName.permission(node.toLowerCase(Locale.ROOT));
            if (!lower.startsWith("cubora.homes.")) continue;
            try {
                best = Math.max(best, Integer.parseInt(lower.substring("cubora.homes.".length())));
            } catch (NumberFormatException ignored) {
                // cubora.homes.unlimited and friends
            }
        }
        return best;
    }
}
