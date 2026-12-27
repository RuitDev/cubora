package com.mcserver.discordbot.game.hub;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;

/**
 * Lets players come in at the hub itself. When they came in where they left and were brought to the hub a moment later,
 * their game had to load two worlds at once and stood still meanwhile, at every join.
 */
final class Arrival implements Listener {

    /** Who never got further than the door is forgotten when there are this many. */
    private static final int MOST = 500;

    private static final int WAIT_SECONDS = 5;

    private final BiFunction<UUID, Location, Location> where;
    /** Where they would have come in. */
    private final Map<UUID, Location> moved = new ConcurrentHashMap<>();

    /** @param where the place to come in instead of the given one, or null to leave it. Asked on the main thread. */
    Arrival(BiFunction<UUID, Location, Location> where) {
        this.where = where;
    }

    void start(Plugin plugin) {
        Class<?> found;
        try {
            found = Class.forName("io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent"); // Minecraft 1.21.9 and newer
        } catch (ClassNotFoundException e) {
            Bukkit.getPluginManager().registerEvent(PlayerSpawnLocationEvent.class, this, EventPriority.HIGH, (self, event) -> {
                if (!(event instanceof PlayerSpawnLocationEvent e2)) return;
                Location to = to(e2.getPlayer().getUniqueId(), e2.getSpawnLocation());
                if (to != null) e2.setSpawnLocation(to);
            }, plugin);
            return;
        }
        try {
            Method connection = found.getMethod("getConnection");
            Method profile = connection.getReturnType().getMethod("getProfile");
            Method get = found.getMethod("getSpawnLocation");
            Method set = found.getMethod("setSpawnLocation", Location.class);
            Bukkit.getPluginManager().registerEvent(found.asSubclass(Event.class), this, EventPriority.HIGH, (self, event) -> {
                try {
                    var who = (com.destroystokyo.paper.profile.PlayerProfile) profile.invoke(connection.invoke(event));
                    Location from = (Location) get.invoke(event);
                    if (who.getId() == null) return;
                    Location to = Bukkit.isPrimaryThread() ? to(who.getId(), from)
                            : Bukkit.getScheduler().callSyncMethod(plugin, () -> to(who.getId(), from)).get(WAIT_SECONDS, TimeUnit.SECONDS);
                    if (to != null) set.invoke(event, to);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ReflectiveOperationException | ExecutionException | TimeoutException | CancellationException e) {
                    plugin.getLogger().warning("Could not bring a player straight to the hub: " + e);
                }
            }, plugin);
        } catch (NoSuchMethodException e) {
            plugin.getLogger().warning("Players come to the hub a moment after they join: " + e.getMessage());
        }
    }

    void stop() {
        HandlerList.unregisterAll(this);
        moved.clear();
    }

    private Location to(UUID player, Location from) {
        Location to = where.apply(player, from);
        if (to == null) return null;
        if (moved.size() >= MOST) moved.clear();
        moved.put(player, from);
        return to;
    }

    /** Where the player would have come in, or null when they came in there. Answers once. */
    Location from(UUID player) {
        return moved.remove(player);
    }
}
