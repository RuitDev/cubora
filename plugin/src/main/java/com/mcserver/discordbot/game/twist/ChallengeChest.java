package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.LoreWrap;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Draws a {@link ChallengeScreen} as a chest: a glass frame, the choices inside, the controls evenly spaced below. */
final class ChallengeChest implements MenuManager.Page {

    private static final int WRAP = 38;
    /** Choices in one row and rows of them, inside the frame. */
    private static final int WIDE = 7;
    private static final int HIGH = 4;
    /** Columns of the bottom row for one to seven controls. */
    private static final int[][] SPREAD = {{4}, {3, 5}, {2, 4, 6}, {1, 3, 5, 7}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};

    private final TwistsModule module;
    private ChallengeScreen.View view;
    private int page;

    ChallengeChest(TwistsModule module, ChallengeScreen.View view) {
        this.module = module;
        this.view = view;
    }

    @Override
    public MenuManager.Menu render(Player player) {
        ChallengeScreen screen = module.screen(player, view);
        List<ChallengeScreen.Button> choices = screen.buttons().stream().filter(b -> !b.control()).toList();
        List<ChallengeScreen.Button> controls = screen.buttons().stream().filter(ChallengeScreen.Button::control).toList();
        int pages = Math.max(1, (choices.size() + WIDE * HIGH - 1) / (WIDE * HIGH));
        page = Math.max(0, Math.min(page, pages - 1));
        MenuManager.Menu menu = new MenuManager.Menu(screen.title(), 6);
        ItemStack side = Items.make(Material.PURPLE_STAINED_GLASS_PANE, " ");
        ItemStack corner = Items.make(Material.MAGENTA_STAINED_GLASS_PANE, " ");
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9, col = slot % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) menu.set(slot, (row == 0 || row == 5) && (col == 0 || col == 8) ? corner : side, null);
        }
        menu.set(4, Items.make(Material.BOOK, 1, "§d" + screen.title(), wrap(player, screen.text())), null);
        List<ChallengeScreen.Button> shown = choices.subList(page * WIDE * HIGH, Math.min(choices.size(), (page + 1) * WIDE * HIGH));
        for (int i = 0; i < shown.size(); i++) {
            int inRow = Math.min(WIDE, shown.size() - i / WIDE * WIDE);
            // A short row stands in the middle, evenly spaced.
            put(menu, player, (1 + i / WIDE) * 9 + SPREAD[inRow - 1][i % WIDE], shown.get(i));
        }
        if (!controls.isEmpty()) {
            int[] spread = SPREAD[Math.min(controls.size(), SPREAD.length) - 1];
            for (int i = 0; i < spread.length; i++) put(menu, player, 45 + spread[i], controls.get(i));
        }
        if (page > 0) menu.set(45, Items.make(Material.ARROW, "§ePrevious page"), e -> { page--; MenuManager.refresh(player); });
        if (page < pages - 1) menu.set(53, Items.make(Material.ARROW, "§eNext page"), e -> { page++; MenuManager.refresh(player); });
        return menu;
    }

    /** Translated before it is broken into lines, or the sentences would not be found. */
    private static List<String> wrap(Player player, List<String> lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) out.addAll(LoreWrap.wrap("§7" + Msg.tr(player, line), WRAP));
        return out;
    }

    private void put(MenuManager.Menu menu, Player player, int slot, ChallengeScreen.Button button) {
        Material m = Material.matchMaterial(button.icon());
        String colour = switch (button.state()) {
            case CHOSEN -> "§a✔ ";
            case BLOCKED -> "§8";
            case NORMAL -> button.control() ? "§e" : "§d";
        };
        menu.set(slot, Items.make(m == null || !m.isItem() ? Material.PAPER : m, 1, colour + button.name(), wrap(player, button.about())), e -> {
            ChallengeScreen.View next = module.act(player, view, button.action());
            if (next == null) {
                MenuManager.close(player);
                return;
            }
            if (!next.page().equals(view.page())) page = 0;
            view = next;
            MenuManager.refresh(player);
        });
    }
}
