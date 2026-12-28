package com.mcserver.discordbot.game.sound;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.gui.MenuManager;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Server;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Makes some worlds stand still: nobody there moves, does or suffers anything. When everybody on the server is in those
 * worlds, Minecraft itself stops too (1.20.4 and newer), so that creatures and arrows hang in the air. Nothing of it is
 * saved with a player, so a crash leaves nobody stuck. Main thread only.
 */
final class Standstill implements Listener {

    private static final List<String> STILL = List.of("movement_speed", "jump_strength", "gravity");
    private static final int FROST_EVERY = 5;

    private final Plugin plugin;
    private final NamespacedKey key = new NamespacedKey("cubora", "standstill");
    private final UUID id = UUID.fromString("c0b0fa5e-50d5-4c0b-8a5e-5011d5c0b0fb");
    private Set<String> worlds = Set.of();
    /** Who is held, and how fast they were going. */
    private final Map<UUID, Vector> held = new HashMap<>();
    private BukkitTask frost;
    private boolean stoppedTime;

    Standstill(Plugin plugin) {
        this.plugin = plugin;
    }

    boolean on() {
        return frost != null;
    }

    void begin(Set<String> where) {
        if (on()) return;
        worlds = Set.copyOf(where);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        frost = Bukkit.getScheduler().runTaskTimer(plugin, this::keep, 0, FROST_EVERY);
        if (Bukkit.getOnlinePlayers().stream().allMatch(this::here)) time(true);
    }

    void end() {
        if (!on()) return;
        frost.cancel();
        frost = null;
        HandlerList.unregisterAll(this);
        for (UUID each : List.copyOf(held.keySet())) free(Bukkit.getPlayer(each), each);
        time(false);
        worlds = Set.of();
    }

    private boolean here(Entity e) {
        return worlds.contains(e.getWorld().getName());
    }

    /** Also takes in who comes during the pause. */
    private void keep() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!here(p)) {
                if (stoppedTime) time(false); // somebody plays elsewhere now
                continue;
            }
            if (!held.containsKey(p.getUniqueId())) hold(p);
            p.setFreezeTicks(p.getMaxFreezeTicks()); // the frost at the edge of the screen
        }
    }

    private void hold(Player p) {
        held.put(p.getUniqueId(), p.getVelocity());
        p.setVelocity(new Vector());
        for (String name : STILL) {
            AttributeInstance attribute = attribute(p, name);
            if (attribute != null) attribute.addTransientModifier(ServerCompat.modifier(key, id, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    private void free(Player p, UUID who) {
        Vector speed = held.remove(who);
        if (p == null || speed == null) return;
        for (String name : STILL) {
            AttributeInstance attribute = attribute(p, name);
            if (attribute != null) ServerCompat.removeModifier(attribute, key);
        }
        p.setFreezeTicks(0);
        p.setVelocity(speed);
    }

    private static AttributeInstance attribute(Player p, String name) {
        Attribute found = ServerCompat.attribute(name);
        return found == null ? null : p.getAttribute(found);
    }

    /** Minecraft's own standstill, which came with 1.20.3. One that somebody else began stays theirs. */
    private void time(boolean stop) {
        if (stop == stoppedTime) return;
        try {
            Object ticks = Server.class.getMethod("getServerTickManager").invoke(Bukkit.getServer());
            Class<?> type = Class.forName("org.bukkit.ServerTickManager");
            if (stop && (boolean) type.getMethod("isFrozen").invoke(ticks)) return;
            Method set = type.getMethod("setFrozen", boolean.class);
            set.invoke(ticks, stop);
            stoppedTime = stop;
        } catch (ReflectiveOperationException e) {
            // An older version: creatures walk on, but nobody can be hurt.
        }
    }

    // ---- nothing happens meanwhile

    private void stop(Cancellable e, Entity who) {
        if (here(who)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent e) {
        if (!held.containsKey(e.getPlayer().getUniqueId()) || !here(e.getPlayer()) || e.getTo() == null) return;
        if (e instanceof org.bukkit.event.player.PlayerTeleportEvent || e.getFrom().toVector().distanceSquared(e.getTo().toVector()) < 0.0001) return;
        e.setTo(new org.bukkit.Location(e.getFrom().getWorld(), e.getFrom().getX(), e.getFrom().getY(), e.getFrom().getZ(), e.getTo().getYaw(), e.getTo().getPitch()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrime(ExplosionPrimeEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onExplode(EntityExplodeEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLaunch(ProjectileLaunchEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEat(PlayerItemConsumeEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onIgnite(BlockIgniteEvent e) {
        if (worlds.contains(e.getBlock().getWorld().getName())) e.setCancelled(true);
    }

    /** Menus of Cubora still work, items don't move. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuManager.Menu)) stop(e, e.getWhoClicked());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (!here(e.getPlayer())) free(e.getPlayer(), e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        free(e.getPlayer(), e.getPlayer().getUniqueId());
    }
}
