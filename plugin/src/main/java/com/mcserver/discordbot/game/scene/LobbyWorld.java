package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.hub.HubFigures;
import com.mcserver.discordbot.game.mode.LandGuard;
import com.mcserver.discordbot.game.util.Msg;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A place that Cubora built, with figures to click and a few items in the hand that do things. Nobody is hurt, gets
 * hungry, loses an item or changes a block there. Idle while there is no such world. Main thread only.
 */
public abstract class LobbyWorld extends LandGuard {

    /** @param size how big it is, 1 as Minecraft makes it @param text lines over its head */
    public record Figure(String look, double size, String text, Consumer<Player> click) { }

    /** An item in the hotbar, counted from 0. */
    public record Tool(int slot, Material icon, String name, String about, Consumer<Player> use) { }

    private static final NamespacedKey ITEM = new NamespacedKey("cubora", "lobby_item");
    private static final long CLICK_MILLIS = 400;

    private final Supplier<World> world;
    /** The player has the items of this world and is in no match. */
    private final Predicate<Player> ready;
    protected final Stage stage;
    private final HubFigures figures = new HubFigures();
    private final Map<String, Consumer<Player>> clicks = new HashMap<>();
    private final Map<UUID, Long> clicked = new HashMap<>();
    private World known;
    private int ticks;

    protected LobbyWorld(Supplier<World> world, Predicate<Player> ready, Stage stage) {
        this.world = world;
        this.ready = ready;
        this.stage = stage;
    }

    /** In the order of the places of the map; null leaves a place empty. */
    protected abstract List<Figure> figures();

    protected abstract List<Tool> tools(Player p);

    /** The world was opened. */
    protected void opened(World w) { }

    /** Every second while the world is open. */
    protected void second(World w) { }

    /** Every tick for each player who is in the lobby and in nothing else. */
    protected void look(Player p) { }

    /** Whether this player has the items of the lobby in their hands right now. */
    protected boolean carries(Player p) {
        return true;
    }

    public final World world() {
        return world.get();
    }

    public final boolean in(Player p) {
        World w = world.get();
        return w != null && p.getWorld() == w;
    }

    /** In this world and in no match. */
    public final boolean here(Player p) {
        return in(p) && ready.test(p);
    }

    /** Where players arrive. */
    public Location spawn(World w) {
        stage.in(w);
        GameMap m = stage.map();
        if (m == null) return w.getSpawnLocation().add(0.5, 0, 0.5);
        Location at = stage.at(w, m.spawns.get(0));
        return at.add((Math.random() - 0.5) * 1.6, 0, (Math.random() - 0.5) * 1.6);
    }

    public final void tick() {
        World w = world.get();
        if (w != known) {
            known = w;
            figures.clear();
            clicks.clear();
            stage.in(w);
            if (w != null) {
                w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
                w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
                w.setGameRule(GameRule.DO_FIRE_TICK, false);
                w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
                w.setSpawnLocation(stage.x, stage.y + 1, stage.z);
                opened(w);
            }
        }
        if (w == null) return;
        ticks++;
        for (Player p : w.getPlayers()) {
            if (!ready.test(p) || p.isDead()) continue;
            if (p.getGameMode() == GameMode.SURVIVAL && carries(p)) p.setGameMode(GameMode.ADVENTURE);
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue; // staff looking around
            if (ticks % 5 == 0 && carries(p)) items(p);
            if (stage.map() != null && p.getLocation().getY() < stage.y + stage.map().box.y1() && rescues(p)) {
                p.setFallDistance(0);
                p.teleport(spawn(w));
            }
            look(p);
        }
        if (ticks % 2 == 0) figures.look();
        if (ticks % 20 != 0) return;
        second(w);
        if (stage.stands()) show(w);
    }

    /** Whether who fell out of the map comes back to where they arrived. */
    protected boolean rescues(Player p) {
        return true;
    }

    private void show(World w) {
        List<HubFigures.Wanted> wanted = new ArrayList<>();
        clicks.clear();
        List<Figure> all = figures();
        List<GameMap.Spot> spots = stage.map().figures;
        for (int i = 0; i < Math.min(all.size(), spots.size()); i++) {
            Figure f = all.get(i);
            if (f == null) continue;
            wanted.add(new HubFigures.Wanted("figure" + i, stage.at(w, spots.get(i)), f.look(), f.text(), f.size()));
            clicks.put("figure" + i, f.click());
        }
        extra(w, wanted);
        figures.show(wanted);
    }

    /** More floating texts. */
    protected void extra(World w, List<HubFigures.Wanted> wanted) { }

    public void close() {
        figures.clear();
    }

    // ---- items

    private static String tool(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(ITEM, PersistentDataType.STRING);
    }

    /** These items and nothing else. */
    private void items(Player p) {
        var inv = p.getInventory();
        List<Tool> tools = tools(p);
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack there = inv.getItem(i);
            Tool wanted = null;
            for (Tool t : tools) if (t.slot == i) wanted = t;
            if (wanted == null ? there == null : wanted.name.equals(tool(there))) continue;
            if (wanted == null) {
                inv.setItem(i, null);
                continue;
            }
            ItemStack item = Items.make(wanted.icon, 1, "§b§l" + Msg.tr(p, wanted.name), List.of("§7" + Msg.tr(p, wanted.about)));
            ItemMeta meta = item.getItemMeta();
            meta.getPersistentDataContainer().set(ITEM, PersistentDataType.STRING, wanted.name);
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }
    }

    private boolean again(Player p) {
        long now = System.currentTimeMillis();
        Long last = clicked.put(p.getUniqueId(), now);
        return last != null && now - last < CLICK_MILLIS;
    }

    /** The things of a kit are no progress. */
    @EventHandler(ignoreCancelled = true)
    public void onAdvancement(com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onRecipe(org.bukkit.event.player.PlayerRecipeDiscoverEvent e) {
        if (in(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        String name = in(p) ? tool(e.getItem()) : null;
        if (name == null || !e.getAction().isRightClick()) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND || !ready.test(p) || again(p)) return;
        for (Tool t : tools(p)) if (t.name.equals(name)) t.use.accept(p);
    }

    // ---- figures

    private boolean click(Player p, Entity at) {
        String key = figures.keyOf(at);
        if (key == null) return false;
        Consumer<Player> what = clicks.get(key);
        if (what != null && here(p) && !again(p)) what.accept(p);
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEntityEvent e) {
        if (click(e.getPlayer(), e.getRightClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickAt(PlayerInteractAtEntityEvent e) {
        if (figures.keyOf(e.getRightClicked()) != null) e.setCancelled(true);
    }

    /** A left click. Figures can't be hurt, so there is no damage event for it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (click(e.getPlayer(), e.getAttacked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBurn(EntityCombustEvent e) {
        if (figures.keyOf(e.getEntity()) != null) e.setCancelled(true);
    }

    // ---- nothing happens to anybody here

    /** Whether nothing can happen to this player now. */
    protected boolean safe(Player p) {
        return here(p);
    }

    private void stop(Cancellable e, Entity who) {
        if (who instanceof Player p && safe(p) && p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDamage(EntityDamageEvent e) {
        if (figures.keyOf(e.getEntity()) != null) e.setCancelled(true);
        else if (!e.getCause().name().equals("KILL")) stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onHunger(FoodLevelChangeEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSlot(InventoryClickEvent e) {
        if (e.getClickedInventory() == e.getWhoClicked().getInventory() || tool(e.getCurrentItem()) != null || tool(e.getCursor()) != null) stop(e, e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (tool(e.getOldCursor()) != null) stop(e, e.getWhoClicked());
    }

    @EventHandler
    public void onLeave(PlayerQuitEvent e) {
        clicked.remove(e.getPlayer().getUniqueId());
    }

    // ---- the land

    protected static boolean staff(Player p) {
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("cubora.worlds.admin");
    }

    @Override
    protected boolean covers(World w) {
        return w == world.get();
    }

    @Override
    protected Object region(World w, int x, int z) {
        return "lobby";
    }

    @Override
    protected boolean mayBuild(Player p, Location at) {
        return staff(p);
    }

    @Override
    protected boolean mayUse(Player p, Location at) {
        return mayBuild(p, at);
    }

    @Override
    protected String refusal(Player p, Location at) {
        return "Nothing can be changed here.";
    }
}
