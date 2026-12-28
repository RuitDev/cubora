package com.mcserver.discordbot.game.loadout;

import com.mcserver.discordbot.game.arena.PlayerKeeper;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * {@code /kiteditor}: sorts the items of every kit, and makes kits of one's own. The player's real items are put aside
 * and their inventory is the kit while a chest is open over it, so everything is moved the way it always is. Closing it
 * saves. Main thread only.
 */
public final class KitEditor implements CommandExecutor, Listener {

    /** @param id the name its layout is saved under @param give fills an empty inventory with it */
    public record Kit(String id, String label, Material icon, Consumer<Player> give) { }

    private static final NamespacedKey KEY = new NamespacedKey("cubora", "kit_item");
    private static final int BACK = Loadouts.OFF + 1;

    /** The chest over the inventory. */
    private final class Table implements InventoryHolder {
        final Kit kit;
        /** The number of the player's own kit, or 0. */
        final int own;
        final Inventory chest;
        final Map<Integer, Consumer<InventoryClickEvent>> buttons = new HashMap<>();
        /** The slots that hold real items: 36 the off hand, 37 to 40 the armour, by their place in the chest. */
        final Map<Integer, Integer> holds = new HashMap<>();
        Palette page = Palette.WEAPONS;
        boolean discard;

        Table(Player p, Kit kit, int own) {
            this.kit = kit;
            this.own = own;
            chest = Bukkit.createInventory(this, own > 0 ? 54 : 27, net.kyori.adventure.text.Component.text(Msg.tr(p, own > 0 ? "Your kit " + own : kit.label)));
        }

        @Override
        public Inventory getInventory() {
            return chest;
        }

        void button(int slot, Material icon, String name, String about, Consumer<InventoryClickEvent> click) {
            chest.setItem(slot, Items.make(icon, name, about.isEmpty() ? new String[0] : new String[] {"§7" + about}));
            buttons.put(slot, click);
        }

        void hold(int slot, int what, ItemStack item) {
            holds.put(slot, what);
            chest.setItem(slot, item);
        }
    }

    private final Plugin plugin;
    private final PlayerKeeper keeper;
    private final PlayerSaves saves;
    private final Loadouts loadouts;
    private final Supplier<List<Kit>> kits;
    /** Why a player can't put their items aside right now, or null. */
    private final Function<Player, String> refusal;
    private final Map<UUID, Table> open = new HashMap<>();

    public KitEditor(Plugin plugin, PlayerKeeper keeper, PlayerSaves saves, Loadouts loadouts, Supplier<List<Kit>> kits, Function<Player, String> refusal) {
        this.plugin = plugin;
        this.keeper = keeper;
        this.saves = saves;
        this.loadouts = loadouts;
        this.kits = kits;
        this.refusal = refusal;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) open(p);
        else Msg.err(sender, "Only players can do this.");
        return true;
    }

    /** Which kit. */
    public void open(Player p) {
        List<Kit> all = kits.get();
        Dialogs.Screen screen = Dialogs.screen("Your kits").columns(2).text("Make a kit of your own, or sort the items of a kit as you like them.");
        for (int n = 1; n <= Loadouts.OWN; n++) {
            int number = n;
            boolean there = loadouts.own(p.getUniqueId(), n) != null;
            boolean chosen = there && loadouts.chosen(p.getUniqueId()) == n;
            screen.button((chosen ? "§a" : "") + "Your kit " + n, there ? chosen ? "You fight with this one in Own kits." : "Change it, and fight with it." : "Empty. Fill it with what you like.",
                    there ? Material.CHEST : Material.GLASS, v -> edit(v, null, number));
        }
        for (Kit k : all) screen.button(k.label, saves.get(p.getUniqueId(), "layout." + k.id) == null ? "" : "Sorted your way", k.icon, v -> edit(v, k, 0));
        screen.open(p);
    }

    /** Straight to one kit. */
    public void open(Player p, String id) {
        for (Kit k : kits.get()) if (k.id.equals(id)) edit(p, k, 0);
    }

    private void edit(Player p, Kit kit, int own) {
        String no = keeper.busy(p) ? "Not during a match." : refusal.apply(p);
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        com.mcserver.discordbot.game.gui.MenuManager.close(p);
        keeper.enter(p, ok -> {
            if (!ok) {
                if (p.isOnline()) Msg.err(p, "Your items could not be put aside. Try again.");
                return;
            }
            Table t = new Table(p, kit, own);
            open.put(p.getUniqueId(), t);
            fill(p, t, false);
            p.openInventory(t.chest);
        });
    }

    // ---- what is on the table

    private static ItemStack mark(ItemStack item, String key) {
        if (item == null || key == null) return item;
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, key);
        item.setItemMeta(meta);
        return item;
    }

    private static String key(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    /** @param fresh as the kit is without the player's own order */
    private void fill(Player p, Table t, boolean fresh) {
        p.getInventory().clear();
        t.buttons.clear();
        t.holds.clear();
        t.chest.clear();
        if (t.own > 0) {
            own(p, t, fresh);
            return;
        }
        t.kit.give.accept(p);
        ItemStack[] items = Loadouts.read(p);
        String[] keys = Loadouts.keys(items);
        int[] from = Loadouts.arrange(keys, fresh ? Map.of() : Loadouts.parse(saves.get(p.getUniqueId(), "layout." + t.kit.id)));
        ItemStack[] now = new ItemStack[items.length];
        for (int i = 0; i < now.length; i++) now[i] = from[i] < 0 ? null : mark(items[from[i]].clone(), keys[from[i]]);
        ItemStack off = now[Loadouts.OFF];
        now[Loadouts.OFF] = null;
        Loadouts.write(p, now);
        for (int i = 0; i < 27; i++) t.chest.setItem(i, Items.pane(Material.GRAY_STAINED_GLASS_PANE));
        t.chest.setItem(4, Items.make(Material.BOOK, "§f" + Msg.tr(p, "Put every item where you want it"), "§7" + Msg.tr(p, "Below is your inventory and your hotbar.")));
        t.chest.setItem(12, Items.make(Material.SHIELD, "§f" + Msg.tr(p, "Other hand"), "§7" + Msg.tr(p, "What lies to the right is in it.")));
        t.hold(13, Loadouts.OFF, off);
        done(p, t, 18);
    }

    private void done(Player p, Table t, int row) {
        t.button(row, Material.RED_DYE, "§c" + Msg.tr(p, "Don't save"), "", e -> {
            t.discard = true;
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
        });
        t.button(row + 4, Material.CLOCK, "§e" + Msg.tr(p, t.own > 0 ? "Empty it" : "As it was"), Msg.tr(p, t.own > 0 ? "Takes everything out" : "The order the kit comes with"), e -> later(p, t, () -> fill(p, t, true)));
        t.button(row + 8, Material.LIME_DYE, "§a" + Msg.tr(p, "Save"), Msg.tr(p, "Closing saves it too"), e -> Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory()));
    }

    private void later(Player p, Table t, Runnable then) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (open.get(p.getUniqueId()) == t) then.run();
        });
    }

    private void own(Player p, Table t, boolean fresh) {
        Map<Integer, String> kit = fresh ? Map.of() : Loadouts.parse(loadouts.own(p.getUniqueId(), t.own));
        ItemStack[] rest = new ItemStack[5];
        kit.forEach((slot, what) -> {
            ItemStack item = Palette.read(what);
            if (item == null) return;
            mark(item, what.substring(what.indexOf(' ') + 1));
            if (slot < Loadouts.OFF) p.getInventory().setItem(slot, item);
            else rest[slot - Loadouts.OFF] = item;
        });
        page(p, t);
        String[] names = {"Other hand", "Helmet", "Chestplate", "Leggings", "Boots"};
        for (int i = 27; i < 54; i++) t.chest.setItem(i, Items.pane(Material.GRAY_STAINED_GLASS_PANE));
        for (int i = 0; i < 5; i++) {
            int slot = 36 + (i == 0 ? 6 : i);
            t.hold(slot, Loadouts.OFF + i, rest[i]);
            t.chest.setItem(slot - 9, Items.make(i == 0 ? Material.SHIELD : List.of(Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS).get(i - 1), "§f" + Msg.tr(p, names[i]),
                    "§7" + Msg.tr(p, "Put it below")));
        }
        done(p, t, 45);
    }

    /** The three upper lines: tabs, then what can be taken. */
    private void page(Player p, Table t) {
        for (int i = 0; i < 27; i++) {
            t.buttons.remove(i);
            t.chest.setItem(i, null);
        }
        List<String> lines = t.page.known();
        for (int i = 0; i < Math.min(lines.size(), 27); i++) {
            String line = lines.get(i);
            ItemStack item = Loadouts.item(line);
            item.setAmount(item.getMaxStackSize());
            t.chest.setItem(i, item);
            t.buttons.put(i, e -> take(p, e, line));
        }
        // The tabs stand to the right of the armour.
        Palette[] tabs = Palette.values();
        for (int i = 0; i < tabs.length; i++) {
            Palette tab = tabs[i];
            int slot = new int[] {46, 47, 48, 50, 51}[i];
            later(p, t, () -> t.button(slot, tab.icon, (tab == t.page ? "§a" : "§f") + Msg.tr(p, tab.label), "", e -> {
                t.page = tab;
                later(p, t, () -> page(p, t));
            }));
        }
    }

    /** A click takes a stack, with the right button one; with something in the hand it goes away. Shift puts it into the kit. */
    private static void take(Player p, InventoryClickEvent e, String line) {
        ItemStack held = e.getView().getCursor();
        if (held != null && !held.getType().isAir()) {
            e.getView().setCursor(null);
            return;
        }
        ItemStack item = mark(Loadouts.item(line), line);
        item.setAmount(e.isRightClick() ? 1 : item.getMaxStackSize());
        if (!e.isShiftClick()) {
            e.getView().setCursor(item);
            return;
        }
        int free = p.getInventory().firstEmpty();
        if (free >= 0) p.getInventory().setItem(free, item);
    }

    // ---- clicks

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table t) || !(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null) { // beside the window
            e.setCancelled(true);
            if (t.own > 0) e.getView().setCursor(null);
            return;
        }
        if (e.getClickedInventory() == t.chest) {
            e.setCancelled(true);
            Consumer<InventoryClickEvent> button = t.buttons.get(e.getSlot());
            if (button != null) button.accept(e);
            else if (t.holds.containsKey(e.getSlot())) swap(p, t, e);
            return;
        }
        switch (e.getAction()) {
            case MOVE_TO_OTHER_INVENTORY -> {
                e.setCancelled(true);
                if (t.own > 0) wear(t, e);
                else quick(p, e);
            }
            case COLLECT_TO_CURSOR, DROP_ALL_CURSOR, DROP_ALL_SLOT, DROP_ONE_CURSOR, DROP_ONE_SLOT -> e.setCancelled(true);
            default -> {
                // The key for the other hand would put it where nobody sees it.
                boolean swaps = e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND;
                e.setCancelled(swaps);
            }
        }
    }

    /** The slots of the chest that hold something: what is in the hand and what lies there change places. */
    private static void swap(Player p, Table t, InventoryClickEvent e) {
        int what = t.holds.get(e.getSlot());
        ItemStack held = e.getView().getCursor();
        boolean empty = held == null || held.getType().isAir();
        if (!empty && what >= BACK && !Palette.fits(held, what - BACK)) return;
        ItemStack there = t.chest.getItem(e.getSlot());
        t.chest.setItem(e.getSlot(), empty ? null : held.clone());
        e.getView().setCursor(there);
    }

    /** Shift with armour in a kit of one's own puts it on, and takes anything else out. */
    private static void wear(Table t, InventoryClickEvent e) {
        ItemStack item = e.getCurrentItem();
        if (item == null) return;
        for (Map.Entry<Integer, Integer> h : t.holds.entrySet()) {
            if (h.getValue() < BACK || !Palette.fits(item, h.getValue() - BACK)) continue;
            ItemStack was = t.chest.getItem(h.getKey());
            t.chest.setItem(h.getKey(), item.clone());
            e.setCurrentItem(was);
            return;
        }
        e.setCurrentItem(null);
    }

    /** Shift moves an item between the hotbar and the rest, as it does without a chest. */
    private static void quick(Player p, InventoryClickEvent e) {
        int slot = e.getSlot();
        boolean bar = slot < 9;
        for (int i = bar ? 9 : 0; i < (bar ? 36 : 9); i++) {
            if (p.getInventory().getItem(i) != null) continue;
            p.getInventory().setItem(i, e.getCurrentItem());
            p.getInventory().setItem(slot, null);
            return;
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table t)) return;
        for (int raw : e.getRawSlots()) if (raw < t.chest.getSize()) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Table t) || !(e.getPlayer() instanceof Player p) || open.get(p.getUniqueId()) != t) return;
        ItemStack held = e.getView().getCursor();
        if (held != null && !held.getType().isAir()) {
            e.getView().setCursor(null);
            int free = p.getInventory().firstEmpty();
            if (free >= 0) p.getInventory().setItem(free, held);
        }
        open.remove(p.getUniqueId());
        if (!t.discard) save(p, t);
        // Not inside the event: the way back can be a teleport.
        Bukkit.getScheduler().runTask(plugin, () -> {
            keeper.leave(p);
            if (p.isOnline() && !t.discard) Msg.ok(p, t.own > 0 ? "Your kit " + t.own + " is saved." : "Saved. " + t.kit.label + " comes sorted like this from now on.");
        });
    }

    private void save(Player p, Table t) {
        Map<Integer, String> out = new HashMap<>();
        for (int i = 0; i < Loadouts.OFF; i++) put(out, t, i, p.getInventory().getItem(i));
        t.holds.forEach((slot, what) -> put(out, t, what, t.chest.getItem(slot)));
        if (t.own == 0) {
            loadouts.save(p.getUniqueId(), t.kit.id, out);
            return;
        }
        loadouts.saveOwn(p.getUniqueId(), t.own, out);
        if (!out.isEmpty()) loadouts.choose(p.getUniqueId(), t.own);
    }

    private static void put(Map<Integer, String> out, Table t, int slot, ItemStack item) {
        String key = key(item);
        if (key != null) out.put(slot, t.own > 0 ? Palette.write(key, item.getAmount()) : key);
    }

    // ---- nothing happens to them meanwhile

    private void stop(Cancellable e, Entity who) {
        if (open.containsKey(who.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHurt(EntityDamageEvent e) {
        stop(e, e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        stop(e, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent e) {
        stop(e, e.getEntity());
    }

    /** Before the keeper gives their things back. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        open.remove(e.getPlayer().getUniqueId());
    }
}
