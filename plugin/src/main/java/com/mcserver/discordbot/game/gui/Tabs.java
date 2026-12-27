package com.mcserver.discordbot.game.gui;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A chest in which people choose an item: categories along the top, the items of the open one below, and a bottom row
 * for the page to fill. Show it with {@link MenuManager#openItems}.
 */
public final class Tabs implements MenuManager.Page {

    /** One category. {@code entries} is asked every time the page is drawn. */
    public record Tab(String name, Material icon, Supplier<List<MenuManager.Entry>> entries) { }

    /** Tabs side by side; with more of them the last two slots turn the row. */
    private static final int WIDE = 9;
    private static final int FIRST_ROW = 2;
    private static final int ROWS = 3;

    private final String title;
    private final List<Tab> tabs;
    private final Consumer<MenuManager.Menu> footer;
    private int open;
    private int page;

    /** @param footer puts buttons in the bottom row, or null; columns 1 to 7 are free there */
    public Tabs(String title, List<Tab> tabs, Consumer<MenuManager.Menu> footer) {
        this.title = title;
        this.tabs = List.copyOf(tabs);
        this.footer = footer;
    }

    /** The same without categories, for a list that fits no such order. */
    public static Tabs one(String title, List<MenuManager.Entry> entries, Consumer<MenuManager.Menu> footer) {
        return new Tabs(title, List.of(new Tab(title, Material.PAPER, () -> entries)), footer);
    }

    @Override
    public MenuManager.Menu render(Player player) {
        MenuManager.Menu menu = new MenuManager.Menu(title, 6);
        if (tabs.isEmpty()) return menu;
        open = Paging.clamp(open, tabs.size());
        boolean alone = tabs.size() == 1; // then there is no choice to show, and more room
        if (!alone) head(menu, player);
        List<MenuManager.Entry> all = tabs.get(open).entries().get();
        // A few items stand centred inside the frame; many use the whole width.
        boolean framed = all.size() <= ROWS * 7;
        int first = alone && !framed ? 0 : alone ? 1 : FIRST_ROW;
        int per = framed ? ROWS * 7 : (5 - first) * 9;
        int pages = Paging.pageCount(all.size(), per);
        page = Paging.clamp(page, pages);
        List<MenuManager.Entry> shown = all.subList(Paging.start(page, per), Math.min(all.size(), Paging.start(page, per) + per));
        int[] slots = framed ? centred(shown.size()) : null;
        for (int i = 0; i < shown.size(); i++) {
            MenuManager.Entry e = shown.get(i);
            menu.set(slots == null ? first * 9 + i : slots[i] + (first - FIRST_ROW) * 9, e.item(), e.onClick());
        }
        int bottom = menu.bottomRow();
        if (page > 0) menu.set(bottom, Items.make(Material.ARROW, "§ePrevious page"), e -> turn(player, -1));
        if (page < pages - 1) menu.set(bottom + 8, Items.make(Material.ARROW, "§eNext page"), e -> turn(player, 1));
        if (footer != null) footer.accept(menu);
        for (int slot = 0; slot < bottom; slot++) {
            if ((framed || slot < first * 9) && menu.isFree(slot)) menu.set(slot, Items.pane(Material.BLACK_STAINED_GLASS_PANE), null);
        }
        return menu;
    }

    private void head(MenuManager.Menu menu, Player player) {
        boolean many = tabs.size() > WIDE;
        int fit = many ? WIDE - 2 : WIDE;
        int first = many ? open / fit * fit : 0;
        int count = Math.min(fit, tabs.size() - first);
        int left = many ? 1 : (WIDE - count) / 2;
        for (int i = 0; i < count; i++) {
            int tab = first + i;
            Tab t = tabs.get(tab);
            // An even number leaves the middle free, so that the row stays symmetrical.
            int column = left + i + (!many && count % 2 == 0 && i >= count / 2 ? 1 : 0);
            menu.set(column, Items.make(t.icon(), (tab == open ? "§a" : "§f") + t.name()), e -> show(player, tab));
            if (tab == open) menu.set(9 + column, Items.pane(Material.LIME_STAINED_GLASS_PANE), null);
        }
        if (many && first > 0) menu.set(0, Items.make(Material.ARROW, "§eMore"), e -> show(player, first - 1));
        if (many && first + count < tabs.size()) menu.set(8, Items.make(Material.ARROW, "§eMore"), e -> show(player, first + fit));
    }

    private void show(Player player, int tab) {
        open = tab;
        page = 0;
        MenuManager.refresh(player);
    }

    private void turn(Player player, int by) {
        page += by;
        MenuManager.refresh(player);
    }

    /** Full rows of seven, and what is left over in the middle of the last one. */
    static int[] centred(int count) {
        int[] out = new int[count];
        int rows = (count + 6) / 7;
        int first = rows == 1 ? FIRST_ROW + 1 : FIRST_ROW;
        for (int i = 0; i < count; i++) {
            int row = i / 7;
            int here = Math.min(7, count - row * 7);
            int at = i % 7;
            int column = 4 - here / 2 + at + (here % 2 == 0 && at >= here / 2 ? 1 : 0);
            out[i] = (first + row) * 9 + column;
        }
        return out;
    }
}
