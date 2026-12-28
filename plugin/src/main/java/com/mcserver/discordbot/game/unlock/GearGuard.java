package com.mcserver.discordbot.game.unlock;

import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/** Keeps gear from being crafted, worn or used while something forbids it. It is never taken away. Main thread only. */
final class GearGuard implements Listener {

    private static final long QUIET_MS = 3000;

    private final BiFunction<Player, ItemStack, String> forbids;
    private final Map<UUID, Long> told = new HashMap<>();

    /** @param forbids why a player can't use an item now, or null. Not asked in creative and spectator mode. */
    GearGuard(BiFunction<Player, ItemStack, String> forbids) {
        this.forbids = forbids;
    }

    void clear() {
        told.clear();
    }

    private String why(Player p, ItemStack item) {
        return item == null || free(p) ? null : forbids.apply(p, item);
    }

    static boolean free(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR;
    }

    private boolean refuse(Player p, ItemStack item) {
        String why = why(p, item);
        if (why == null) return false;
        long now = System.currentTimeMillis();
        Long last = told.get(p.getUniqueId());
        if (last == null || now - last >= QUIET_MS) {
            told.put(p.getUniqueId(), now);
            Msg.err(p, why);
        }
        return true;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && refuse(p, e.getRecipe().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSmith(SmithItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && refuse(p, e.getInventory().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (refuse(e.getPlayer(), e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && refuse(p, p.getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    /** Putting armour on with a click, tilling, stripping logs. Doors and chests still open. */
    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction().isRightClick() && e.useItemInHand() != Event.Result.DENY && why(e.getPlayer(), e.getItem()) != null) {
            e.setUseItemInHand(Event.Result.DENY);
            if (e.getClickedBlock() == null || !e.getClickedBlock().getType().isInteractable()) refuse(e.getPlayer(), e.getItem());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (e.isGliding() && e.getEntity() instanceof Player p && refuse(p, p.getInventory().getChestplate())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        told.remove(e.getPlayer().getUniqueId());
    }

    /** Armour that got on somehow goes back into the bags, or to the ground when they are full. */
    void undress(Player p) {
        PlayerInventory bags = p.getInventory();
        ItemStack[] worn = bags.getArmorContents();
        for (int i = 0; i < worn.length; i++) {
            ItemStack off = worn[i];
            if (!refuse(p, off)) continue;
            worn[i] = null;
            bags.setArmorContents(worn);
            for (ItemStack rest : bags.addItem(off).values()) p.getWorld().dropItem(p.getLocation(), rest).setOwner(p.getUniqueId());
            worn = bags.getArmorContents();
        }
    }
}
