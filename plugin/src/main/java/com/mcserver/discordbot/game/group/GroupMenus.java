package com.mcserver.discordbot.game.group;

import com.mcserver.discordbot.game.gui.Dialogs;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;

/**
 * What the menus of /friend, /party and /team share. Their buttons type the command for the player, so permissions,
 * world rules and every check are those of the command and a menu can never do more than chat can. Main thread.
 */
public final class GroupMenus {

    private GroupMenus() { }

    /** A button for each choice; a click goes to its next value. */
    public static void privacy(Dialogs.Screen screen, Player viewer, Privacy privacy, Consumer<Player> again, Privacy.Choice... choices) {
        for (Privacy.Choice c : choices) {
            String now = privacy.get(viewer.getUniqueId(), c);
            Consumer<Player> next = p -> {
                List<String> all = c.options();
                privacy.set(p.getUniqueId(), c, all.get((all.indexOf(privacy.get(p.getUniqueId(), c)) + 1) % all.size()));
                again.accept(p);
            };
            if (c.options().equals(List.of("on", "off"))) screen.toggle(label(c), now.equals("on"), next);
            else screen.button(label(c) + ": " + now, Material.COMPARATOR, next);
        }
    }

    private static String label(Privacy.Choice c) {
        return switch (c) {
            case FRIEND_REQUESTS -> "Friend requests from";
            case FRIEND_ONLINE -> "Friends see me online";
            case FRIEND_TELEPORT -> "Friends teleport to me";
            case PARTY_INVITES -> "Party invites from";
            case CLAN_INVITES -> "Team invites from";
        };
    }

    /** Somebody in a list, with a word when they are online. */
    public static String name(String name, boolean online) {
        return online ? name + " (online)" : name;
    }
}
