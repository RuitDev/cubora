package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import org.bukkit.entity.Player;

/** Shows a {@link DuelScreen}: a dialog where the server can, a chest menu otherwise. */
final class DuelDraw {

    private DuelDraw() { }

    static void open(Player player, DuelScreen screen) {
        Dialogs.Screen out = Dialogs.screen(screen.title());
        for (DuelScreen.Option o : screen.options()) out.button(o.name(), String.join(" ", o.about()), o.icon(), p -> run(p, o.command()));
        if (screen.back() != null) out.back(p -> run(p, screen.back()));
        out.open(player);
    }

    private static void run(Player player, String words) {
        MenuManager.close(player); // a chest stays open otherwise; the next screen opens by itself
        player.performCommand(words.isEmpty() ? "duels" : "duels " + words);
    }
}
