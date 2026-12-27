package com.mcserver.discordbot.game.gui;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Click-menu framework used by homes, warps, kits and every later menu (/help, /settings, /setup).
 *
 * <ul>
 *   <li>Items in a {@link Menu} can never be taken out; each slot may carry a click handler.</li>
 *   <li>A {@link Page} renders a menu on demand. {@link #open} starts a fresh chain, {@link #push} opens a
 *       child page, and the bottom row of every menu gets a <b>Back</b> button (when there is a page to go
 *       back to) and a <b>Close</b> button unless the page already used those slots.</li>
 *   <li>{@link #paged} builds a page of up to 45 entries with previous/next arrows.</li>
 *   <li>The chain is forgotten when the menu is closed, the player quits, or {@link #closeAll} runs.</li>
 * </ul>
 * Where Minecraft can draw screens of buttons ({@link Dialogs}), a page opened with {@link #open} is shown as one: every
 * item with a click becomes a button, every other item a line of text. {@link #openItems} always shows a chest; it is
 * for menus in which people choose an item, such as a shop.
 *
 * <p>All methods must be called on the main server thread. Trading has its own, stricter inventory handling.
 */
public final class MenuManager implements Listener {

    /** Slots in the bottom row, counted from its first slot. */
    private static final int COL_PREVIOUS = 0;
    private static final int COL_BACK = 3;
    private static final int COL_CLOSE = 4;
    private static final int COL_NEXT = 8;

    private static final Map<UUID, NavStack<Page>> STACKS = new HashMap<>();
    /** Whose chain is about items, so it stays a chest. */
    private static final java.util.Set<UUID> CHESTS = new java.util.HashSet<>();
    /** The page being built will be shown as a screen of buttons. */
    private static boolean asButtons;
    private static final int BUTTONS_PER_PAGE = 100;
    /** Who the menu being built is for, so its texts can be in their language. Main thread. */
    private static Player viewer;

    /** The text as the reader of the menu being built should see it. */
    static String tr(String text) {
        return Msg.tr(viewer, text);
    }

    /** Builds the menu for one screen. Called again on every {@link #refresh}, so keep state in the page. */
    @FunctionalInterface
    public interface Page {
        /** The menu to show, or null to close the player's menu instead. */
        Menu render(Player player);
    }

    public static final class Menu implements InventoryHolder {
        private final Inventory inventory;
        private final int rows;
        private final Map<Integer, Consumer<InventoryClickEvent>> handlers = new HashMap<>();
        private final Map<Integer, List<Choice>> choices = new HashMap<>();
        private final String title;
        /** The entries of a paged menu when it is shown as buttons; there is no limit of slots then. */
        private List<Entry> list = List.of();

        public Menu(String title, int rows) {
            this.rows = Math.max(1, Math.min(6, rows));
            this.title = title;
            this.inventory = Bukkit.createInventory(this, this.rows * 9, Component.text(tr(title)));
        }

        public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
            if (slot < 0 || slot >= inventory.getSize()) return;
            inventory.setItem(slot, item);
            if (onClick != null) handlers.put(slot, onClick);
            else handlers.remove(slot);
        }

        /** For an item where the kind of click matters. As a button it asks which of the choices is meant. */
        public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick, Choice... which) {
            set(slot, item, onClick);
            if (which.length > 0) choices.put(slot, List.of(which));
        }

        /** Coloured glass wherever nothing is yet, so that the items stand out. */
        public void fill(Material pane) {
            for (int slot = 0; slot < inventory.getSize(); slot++) if (isFree(slot)) inventory.setItem(slot, Items.pane(pane));
        }

        public int rows() {
            return rows;
        }

        /** First slot of the bottom row, where navigation buttons go. */
        public int bottomRow() {
            return (rows - 1) * 9;
        }

        boolean isFree(int slot) {
            ItemStack item = inventory.getItem(slot);
            return item == null || item.getType() == Material.AIR;
        }

        /** Opens this menu without touching the navigation chain. Prefer {@link MenuManager#open}. */
        public void open(Player player) {
            player.openInventory(inventory);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** What one kind of click on an item does, in words. */
    public record Choice(String label, org.bukkit.event.inventory.ClickType click) { }

    /** One entry of a paged menu; {@code choices} as in {@link Menu#set(int, ItemStack, Consumer, Choice...)}. */
    public record Entry(ItemStack item, Consumer<InventoryClickEvent> onClick, List<Choice> choices) {
        public Entry(ItemStack item, Consumer<InventoryClickEvent> onClick) {
            this(item, onClick, List.of());
        }
    }

    /** A 6-row page showing {@value Paging#PER_PAGE} entries with previous/next arrows. */
    public static Page paged(String title, List<Entry> entries) {
        return new PagedPage(title, () -> entries, 0, null);
    }

    /**
     * Like {@link #paged(String, List)}, but the entries are built again every time the page is drawn, so a click
     * that changes data (a switch, a number) shows its new state after {@link #refresh}.
     */
    public static Page paged(String title, Supplier<List<Entry>> entries) {
        return new PagedPage(title, entries, 0, null);
    }

    /** With buttons of its own in the bottom row; columns 1, 2, 5, 6 and 7 are free there. */
    public static Page paged(String title, Supplier<List<Entry>> entries, Consumer<Menu> footer) {
        return new PagedPage(title, entries, 0, footer);
    }

    /**
     * A small menu in a frame of coloured glass, its entries centred. At most {@value Layout#PER_SCREEN}; use
     * {@link #paged} for more.
     */
    public static Page framed(String title, Supplier<List<Entry>> source) {
        return player -> {
            List<Entry> entries = source.get();
            Menu menu = new Menu(title, Layout.rows(entries.size()));
            int[] slots = Layout.slots(entries.size());
            for (int i = 0; i < slots.length; i++) menu.set(slots[i], entries.get(i).item(), entries.get(i).onClick());
            frame(menu, Material.BLACK_STAINED_GLASS_PANE);
            return menu;
        };
    }

    /** Glass around the edge, above the bottom row, wherever nothing else is. */
    public static void frame(Menu menu, Material pane) {
        ItemStack glass = Items.pane(pane);
        for (int slot = 0; slot < menu.bottomRow(); slot++) {
            boolean edge = slot < 9 || slot % 9 == 0 || slot % 9 == 8;
            if (edge && menu.isFree(slot)) menu.set(slot, glass, null);
        }
    }

    private static final class PagedPage implements Page {
        private final String title;
        private final Supplier<List<Entry>> source;
        private final Consumer<Menu> footer;
        private int page;

        PagedPage(String title, Supplier<List<Entry>> source, int page, Consumer<Menu> footer) {
            this.footer = footer;
            this.title = title;
            this.source = source;
            this.page = page;
        }

        @Override
        public Menu render(Player player) {
            List<Entry> entries = source.get();
            if (asButtons) return buttons(player, entries);
            int pages = Paging.pageCount(entries.size(), Paging.PER_PAGE);
            page = Paging.clamp(page, pages);
            Menu menu = new Menu(title + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : ""), 6);
            int start = Paging.start(page, Paging.PER_PAGE);
            for (int i = 0; i < Paging.PER_PAGE && start + i < entries.size(); i++) {
                Entry entry = entries.get(start + i);
                menu.set(i, entry.item(), entry.onClick());
            }
            int bottom = menu.bottomRow();
            if (page > 0) {
                menu.set(bottom + COL_PREVIOUS, Items.make(Material.ARROW, "§ePrevious page"), e -> { page--; refresh(player); });
            }
            if (page < pages - 1) {
                menu.set(bottom + COL_NEXT, Items.make(Material.ARROW, "§eNext page"), e -> { page++; refresh(player); });
            }
            if (footer != null) footer.accept(menu);
            return menu;
        }

        private Menu buttons(Player player, List<Entry> entries) {
            int pages = Paging.pageCount(entries.size(), BUTTONS_PER_PAGE);
            page = Paging.clamp(page, pages);
            Menu menu = new Menu(title + (pages > 1 ? " (" + (page + 1) + "/" + pages + ")" : ""), 6);
            int start = Paging.start(page, BUTTONS_PER_PAGE);
            List<Entry> list = new ArrayList<>(entries.subList(start, Math.min(entries.size(), start + BUTTONS_PER_PAGE)));
            if (page > 0) list.add(new Entry(Items.make(Material.ARROW, "§ePrevious page"), e -> { page--; refresh(player); }));
            if (page < pages - 1) list.add(new Entry(Items.make(Material.ARROW, "§eNext page"), e -> { page++; refresh(player); }));
            if (list.isEmpty()) list.add(new Entry(Items.make(Material.PAPER, "§7Nothing here yet."), null));
            menu.list = list;
            if (footer != null) footer.accept(menu);
            return menu;
        }
    }

    // ---- navigation ----------------------------------------------------------------------------------

    /** Starts a new chain with {@code page} as its root, replacing any chain the player had. */
    public static void open(Player player, Page page) {
        CHESTS.remove(player.getUniqueId());
        start(player, page);
    }

    /** Like {@link #open}, but always as a chest: for menus in which somebody chooses an item. */
    public static void openItems(Player player, Page page) {
        CHESTS.add(player.getUniqueId());
        start(player, page);
    }

    private static void start(Player player, Page page) {
        NavStack<Page> stack = new NavStack<>();
        stack.reset(page);
        STACKS.put(player.getUniqueId(), stack);
        show(player, page, stack);
    }

    /**
     * Opens {@code page} on top of the one being shown, so Back returns to it. If the player has no menu open
     * it behaves like {@link #open}.
     */
    public static void push(Player player, Page page) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        if (stack == null || stack.isEmpty() || !isOpen(player)) {
            if (stack == null) CHESTS.remove(player.getUniqueId());
            start(player, page);
            return;
        }
        stack.push(page);
        show(player, page, stack);
    }

    /** Like {@link #push}, but a chain that begins here is one of chests. */
    public static void pushItems(Player player, Page page) {
        if (isOpen(player)) push(player, page);
        else openItems(player, page);
    }

    /** The page the player looks at, to open it again later. Null when there is none. */
    public static Page current(Player player) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        return stack == null ? null : stack.current();
    }

    /** Re-renders the page being shown (after its data changed). Does nothing when no chain exists. */
    public static void refresh(Player player) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        if (stack == null || stack.current() == null) return;
        show(player, stack.current(), stack);
    }

    /** Goes back one page; closes the menu when already at the root. */
    public static void back(Player player) {
        NavStack<Page> stack = STACKS.get(player.getUniqueId());
        Page previous = stack == null ? null : stack.back();
        if (previous == null) {
            close(player);
            return;
        }
        show(player, previous, stack);
    }

    /** Closes the player's menu and forgets the chain. */
    public static void close(Player player) {
        STACKS.remove(player.getUniqueId());
        Dialogs.close(player);
        if (inChest(player)) player.closeInventory();
    }

    /** Closes every open menu (module switched off, plugin disabled). */
    public static void closeAll() {
        for (Player online : Bukkit.getOnlinePlayers()) close(online);
        Dialogs.forget();
        STACKS.clear();
        CHESTS.clear();
    }

    /** True when the player is looking at one of our menus. */
    public static boolean isOpen(Player player) {
        return inChest(player) || STACKS.containsKey(player.getUniqueId()) && Dialogs.isOpen(player);
    }

    private static boolean inChest(Player player) {
        return player.getOpenInventory().getTopInventory().getHolder() instanceof Menu;
    }

    /** Old entry point kept for callers that just want a paged list. */
    public static void openPaged(Player player, String title, List<Entry> entries, int page) {
        open(player, new PagedPage(title, () -> entries, page, null));
    }

    private static void show(Player player, Page page, NavStack<Page> stack) {
        Menu menu;
        boolean buttons = !CHESTS.contains(player.getUniqueId()) && Dialogs.supported();
        try {
            viewer = player;
            asButtons = buttons;
            menu = page.render(player);
            if (menu != null && !buttons) decorate(menu, player, stack);
        } catch (RuntimeException e) {
            STACKS.remove(player.getUniqueId());
            player.closeInventory();
            Msg.raw(player, "§cThat menu could not be opened. See the server log.");
            Bukkit.getLogger().warning("[Cubora] Menu render failed: " + e);
            return;
        } finally {
            viewer = null;
            asButtons = false;
        }
        if (menu == null) {
            close(player);
            return;
        }
        if (buttons) asScreen(player, menu, stack);
        else menu.open(player);
    }

    // ---- the same as buttons

    private static final java.util.regex.Pattern CLICK_HINT = java.util.regex.Pattern.compile("(?i)(left.|right.|shift.|double.)?(left.|right.)?click\\b.*");

    private static String plain(Component text) {
        return text == null ? "" : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(text).strip();
    }

    private static List<String> about(ItemStack item) {
        List<String> out = new ArrayList<>();
        List<Component> lore = item.getItemMeta() == null ? null : item.getItemMeta().lore();
        if (lore == null) return out;
        for (Component line : lore) {
            String text = plain(line);
            if (!text.isEmpty() && !CLICK_HINT.matcher(text).matches()) out.add(text); // a button says that by itself
        }
        return out;
    }

    private static void asScreen(Player player, Menu menu, NavStack<Page> stack) {
        Dialogs.Screen screen = Dialogs.screen(menu.title);
        List<Entry> all = new ArrayList<>();
        for (int slot = 0; slot < menu.inventory.getSize(); slot++) {
            if (!menu.isFree(slot)) all.add(new Entry(menu.inventory.getItem(slot), menu.handlers.get(slot), menu.choices.getOrDefault(slot, List.of())));
        }
        all.addAll(menu.list);
        for (Entry entry : all) {
            ItemStack item = entry.item();
            String name = item.getItemMeta() != null && item.getItemMeta().hasDisplayName() ? plain(item.getItemMeta().displayName()) : "";
            if (name.isEmpty()) continue; // glass
            List<String> about = about(item);
            if (entry.onClick() == null) {
                screen.text("§f" + name);
                about.forEach(screen::text);
                continue;
            }
            Consumer<Player> click = p -> {
                if (entry.choices().isEmpty()) entry.onClick().accept(click(p, org.bukkit.event.inventory.ClickType.LEFT));
                else which(p, name, about, entry);
            };
            String more = String.join("\n", about);
            org.bukkit.OfflinePlayer owner = item.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta skull ? skull.getOwningPlayer() : null;
            if (owner != null && owner.getName() != null) screen.player(name, owner.getName(), more, click);
            else screen.button(name, more, item.getType(), click);
        }
        if (stack.canGoBack()) screen.back(MenuManager::back);
        screen.open(player);
    }

    private static void which(Player player, String name, List<String> about, Entry entry) {
        Dialogs.Screen screen = Dialogs.screen(name);
        about.forEach(screen::text);
        for (Choice c : entry.choices()) screen.button(c.label(), entry.item().getType(), p -> entry.onClick().accept(click(p, c.click())));
        screen.back(MenuManager::refresh).open(player);
    }

    /** A click as the menu's code knows it. */
    private static InventoryClickEvent click(Player player, org.bukkit.event.inventory.ClickType type) {
        return new InventoryClickEvent(player.getOpenInventory(), org.bukkit.event.inventory.InventoryType.SlotType.OUTSIDE, -999, type, org.bukkit.event.inventory.InventoryAction.NOTHING);
    }

    /** Fills the bottom row with filler, then Back and Close where the page left those slots free. */
    private static void decorate(Menu menu, Player player, NavStack<Page> stack) {
        int bottom = menu.bottomRow();
        for (int col = 0; col < 9; col++) {
            if (menu.isFree(bottom + col)) menu.set(bottom + col, Items.filler(), null);
        }
        if (stack.canGoBack() && isFiller(menu, bottom + COL_BACK)) {
            menu.set(bottom + COL_BACK, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> back(player));
        }
        if (isFiller(menu, bottom + COL_CLOSE)) {
            menu.set(bottom + COL_CLOSE, Items.make(Material.BARRIER, "§cClose"), e -> close(player));
        }
    }

    private static boolean isFiller(Menu menu, int slot) {
        ItemStack item = menu.getInventory().getItem(slot);
        return item != null && item.getType().name().endsWith("_STAINED_GLASS_PANE") && !menu.handlers.containsKey(slot);
    }

    // ---- events --------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        event.setCancelled(true); // nothing moves in or out of a menu, whichever inventory was clicked
        if (event.getClickedInventory() != top) return;
        Consumer<InventoryClickEvent> handler = menu.handlers.get(event.getSlot());
        if (handler == null) return;
        if (event.getWhoClicked() instanceof Player p) p.playSound(p.getLocation(), "ui.button.click", 0.3f, 1f);
        handler.accept(event);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu)) return;
        // OPEN_NEW fires when we swap one page for another; every other reason means the player is done.
        if (event.getReason() == InventoryCloseEvent.Reason.OPEN_NEW) return;
        if (event.getReason() == InventoryCloseEvent.Reason.PLAYER && Dialogs.isOpen((Player) event.getPlayer())) return; // a screen took its place
        STACKS.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        CHESTS.remove(event.getPlayer().getUniqueId());
        STACKS.remove(event.getPlayer().getUniqueId());
    }
}
