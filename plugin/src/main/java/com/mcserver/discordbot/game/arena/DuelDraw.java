package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** A {@link DuelScreen} as a chest menu in a frame of stained glass. */
final class DuelDraw {

    private DuelDraw() { }

    static MenuManager.Page page(DuelScreen screen) {
        return player -> draw(player, screen);
    }

    private static MenuManager.Menu draw(Player player, DuelScreen screen) {
        int count = screen.options().size();
        int lines = Math.max(1, Math.min(4, (count + 6) / 7));
        int rows = lines + 2;
        MenuManager.Menu menu = new MenuManager.Menu(screen.title(), rows);
        for (int slot = 0; slot < rows * 9; slot++) {
            boolean edge = slot < 9 || slot >= (rows - 1) * 9 || slot % 9 == 0 || slot % 9 == 8;
            // The middle of the bottom row is left to Back and Close.
            if (edge && slot != (rows - 1) * 9 + 3 && slot != (rows - 1) * 9 + 4) menu.set(slot, Items.make(Material.LIGHT_BLUE_STAINED_GLASS_PANE, " "), null);
        }
        for (int i = 0; i < count && i < lines * 7; i++) {
            DuelScreen.Option o = screen.options().get(i);
            int inLine = Math.min(7, count - i / 7 * 7);
            int slot = (i / 7 + 1) * 9 + 1 + (7 - inLine) / 2 + i % 7;
            menu.set(slot, Items.make(o.icon(), 1, o.name(), o.about()), e -> {
                if (!o.command().startsWith("pick ")) MenuManager.close(player);
                player.performCommand("duels " + o.command());
            });
        }
        return menu;
    }
}
