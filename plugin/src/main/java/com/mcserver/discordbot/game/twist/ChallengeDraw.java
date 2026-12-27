package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Puts a {@link ChallengeScreen} in front of a player with {@link Dialogs}, and shows the next one after a click. */
final class ChallengeDraw {

    private ChallengeDraw() { }

    static void open(TwistsModule module, Player player, ChallengeScreen.View view) {
        ChallengeScreen screen = module.screen(player, view);
        Dialogs.Screen out = Dialogs.screen(screen.title()).columns(view.page().equals(ChallengeScreen.View.SHEEP) ? 1 : 2);
        screen.text().forEach(out::text);
        // Start and Stop first, so nobody has to scroll past every challenge to find them.
        List<ChallengeScreen.Button> buttons = new ArrayList<>(screen.buttons().stream().filter(ChallengeScreen.Button::control).toList());
        screen.buttons().stream().filter(b -> !b.control()).forEach(buttons::add);
        for (ChallengeScreen.Button b : buttons) {
            if (b.action().equals("close")) continue; // every screen has a button for that
            if (b.action().equals("back")) {
                out.back(p -> click(module, p, view, b.action()));
                continue;
            }
            Material icon = Material.matchMaterial(b.icon());
            String mark = b.state() == ChallengeScreen.State.CHOSEN ? "§a✔ " : b.state() == ChallengeScreen.State.BLOCKED ? "§8" : "";
            // Translated line by line, or the sentences would not be found.
            String about = String.join("\n", b.about().stream().map(line -> Msg.tr(player, line)).toList());
            out.button(mark + Msg.tr(player, b.name()), about.isEmpty() ? null : about,
                    icon == null || !icon.isItem() ? Material.PAPER : icon, p -> click(module, p, view, b.action()));
        }
        out.open(player);
    }

    private static void click(TwistsModule module, Player player, ChallengeScreen.View view, String action) {
        ChallengeScreen.View next = module.act(player, view, action);
        if (next == null) MenuManager.close(player);
        else open(module, player, next);
    }
}
