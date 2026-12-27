package com.mcserver.discordbot.game.arena;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerPickupArrowEvent;

/** What players on a bridge may do. Matches in arenas have {@link ArenaListener}. */
final class DuelListener implements Listener {

    private final Duels duels;

    DuelListener(Duels duels) {
        this.duels = duels;
    }

    private Bridge of(Entity e) {
        return e instanceof Player p ? duels.bridgeOf(p.getUniqueId()) : null;
    }

    private void stop(Cancellable e, Entity who) {
        if (of(who) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent e) {
        Bridge b = of(e.getPlayer());
        if (b == null) return;
        boolean may = b.buildable(e.getBlock());
        e.setCancelled(!may);
        if (may) b.placed(e.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        Bridge b = of(e.getPlayer());
        if (b == null) return;
        e.setCancelled(!b.breakable(e.getBlock()));
        e.setDropItems(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        Entity by = e instanceof EntityDamageByEntityEvent hit ? hit.getDamager() : null;
        if (by instanceof Projectile shot && shot.getShooter() instanceof Player p) by = p;
        Bridge b = of(e.getEntity());
        if (b == null) {
            if (of(by) != null) e.setCancelled(true);
            return;
        }
        Player victim = (Player) e.getEntity();
        boolean fair = !b.practice() && e.getCause() != EntityDamageEvent.DamageCause.FALL && (by == null || of(by) == b);
        e.setCancelled(!fair);
        if (fair && e.getFinalDamage() >= victim.getHealth()) {
            e.setCancelled(true);
            b.respawn(victim);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Bridge b = of(e.getEntity());
        if (b == null) return;
        e.setCancelled(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        b.respawn(e.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHunger(FoodLevelChangeEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPickup(EntityPickupItemEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onArrow(PlayerPickupArrowEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onOpen(InventoryOpenEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntity(PlayerInteractEntityEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEmpty(PlayerBucketEmptyEvent e) {
        stop(e, e.getPlayer());
    }
}
