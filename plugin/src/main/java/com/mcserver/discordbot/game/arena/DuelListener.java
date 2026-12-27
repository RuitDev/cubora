package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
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
        if (may && b.blasting() && e.getBlock().getType() == Material.TNT) {
            e.setCancelled(true);
            b.light(e.getPlayer(), e.getBlock());
            return;
        }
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

    @EventHandler(priority = EventPriority.HIGH)
    public void onThrow(PlayerInteractEvent e) {
        Bridge b = of(e.getPlayer());
        if (b == null || !b.blasting() || e.getHand() != EquipmentSlot.HAND || e.getItem() == null || e.getItem().getType() != Material.FIRE_CHARGE) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        e.setCancelled(true); // no fire on the block
        b.shoot(e.getPlayer());
    }

    /** Blasts only break what players built there, and throw people. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (!e.getLocation().getWorld().getName().equals(Duels.WORLD)) return;
        Entity by = e.getEntity() instanceof TNTPrimed tnt ? tnt.getSource() : e.getEntity() instanceof Projectile shot && shot.getShooter() instanceof Player p ? p : null;
        Bridge b = of(by);
        e.blockList().removeIf(block -> b == null || !b.breakable(block));
        e.setYield(0);
        if (b != null) b.blast(e.getLocation());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        Entity by = e instanceof EntityDamageByEntityEvent hit ? hit.getDamager() : null;
        if (by instanceof Projectile shot && shot.getShooter() instanceof Player p) by = p;
        if (by instanceof TNTPrimed tnt && tnt.getSource() != null) by = tnt.getSource();
        // A fireball may be hit back.
        if (e.getEntity() instanceof Fireball) return;
        Bridge b = of(e.getEntity());
        if (b == null) {
            if (of(by) != null) e.setCancelled(true);
            return;
        }
        Player victim = (Player) e.getEntity();
        boolean fair = !b.practice() && e.getCause() != EntityDamageEvent.DamageCause.FALL && (by == null || of(by) == b);
        e.setCancelled(!fair);
        // A blast throws far but hurts little, above all the one who made it.
        if (fair && (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION || e.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION)) {
            e.setDamage(Math.min(by == victim ? 1 : 4, e.getDamage() * 0.25));
        }
        if (fair && e.getFinalDamage() >= victim.getHealth()) {
            e.setCancelled(true);
            b.beaten(victim);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Bridge b = of(e.getEntity());
        if (b == null) return;
        e.setCancelled(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        b.beaten(e.getEntity());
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
