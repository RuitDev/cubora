package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import org.bukkit.entity.Player;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Shows a {@link DuelScreen}: a dialog where the server can, a chest menu otherwise. */
final class DuelDraw {

    private DuelDraw() { }

    /** @param before the screen that opened the first one, or null @param command what runs a button's words */
    static void open(Player player, DuelScreen screen, Consumer<Player> before, BiConsumer<Player, String[]> command) {
        Dialogs.Screen out = Dialogs.screen(screen.title()).columns(screen.columns());
        for (String line : screen.text()) out.text(line);
        for (DuelScreen.Option o : screen.options()) {
            if (o.face() != null) out.player(o.name(), o.face(), o.about(), p -> run(p, o.command(), command));
            else out.button(o.name(), o.about(), o.icon(), p -> run(p, o.command(), command));
        }
        if (screen.back() != null) out.back(p -> run(p, screen.back(), command));
        else if (before != null) out.back(before);
        out.open(player);
    }

    private static void run(Player player, String words, BiConsumer<Player, String[]> command) {
        if (!Dialogs.supported()) MenuManager.close(player); // a chest stays open otherwise; the next screen opens by itself
        // Not as a command of its own: from inside a click the server runs that one later, and the next screen would be closed again.
        command.accept(player, words.split(" "));
    }
}
