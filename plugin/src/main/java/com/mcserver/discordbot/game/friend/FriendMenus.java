package com.mcserver.discordbot.game.friend;

import com.mcserver.discordbot.game.group.GroupMenus;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The menu of /friend. */
final class FriendMenus {

    private final FriendsModule friends;
    private final SettingsService settings;
    private final Privacy privacy;

    FriendMenus(FriendsModule friends, SettingsService settings, Privacy privacy) {
        this.friends = friends;
        this.settings = settings;
        this.privacy = privacy;
    }

    /** Online as far as this player may know. */
    private boolean online(Player p, UUID friend) {
        Player f = Bukkit.getPlayer(friend);
        return f != null && friends.seen(p, f);
    }

    void open(Player p) {
        open(p, 0);
    }

    private void open(Player viewer, int page) {
        FriendBook book = friends.book();
        UUID me = viewer.getUniqueId();
        List<UUID> all = book.of(me);
        all.sort(Comparator.comparing((UUID u) -> !online(viewer, u)).thenComparing(u -> book.name(u).toLowerCase(Locale.ROOT)));
        Dialogs.Screen screen = Dialogs.screen("Friends");
        if (all.isEmpty()) screen.text("You have no friends here yet.");
        int asking = book.requestsTo(me).size();
        if (asking > 0) screen.button("Friend requests (" + asking + ")", Material.WRITABLE_BOOK, this::requests);
        screen.button("Add a friend", Material.EMERALD, this::add);
        Screens.list(screen, all, page, u -> screen.player(GroupMenus.name(book.name(u), online(viewer, u)), book.name(u), null, p -> friend(p, u)), to -> open(viewer, to));
        if (!book.requestsFrom(me).isEmpty()) screen.button("Requests you sent", Material.CLOCK, this::sent);
        screen.button("Privacy", Material.COMPARATOR, this::privacy).open(viewer);
    }

    private void add(Player viewer) {
        Screens.player(viewer, "Add a friend", "Send request", o -> !friends.areFriends(viewer.getUniqueId(), o.getUniqueId()),
                (p, name) -> Screens.run(p, "friend add " + name, this::open), this::open);
    }

    private void privacy(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Privacy");
        GroupMenus.privacy(screen, viewer, privacy, this::privacy, Privacy.Choice.FRIEND_REQUESTS, Privacy.Choice.FRIEND_ONLINE, Privacy.Choice.FRIEND_TELEPORT);
        screen.back(this::open).open(viewer);
    }

    private void friend(Player viewer, UUID u) {
        if (!friends.areFriends(viewer.getUniqueId(), u)) {
            open(viewer);
            return;
        }
        String name = friends.book().name(u);
        boolean on = online(viewer, u);
        Dialogs.Screen screen = Dialogs.screen(name).text(on ? "Online" : "Offline");
        if (on && settings.getBoolean("friends.teleport")) screen.button("Teleport", Material.ENDER_PEARL, p -> Screens.leave(p, "friend tp " + name));
        if (on && settings.isModuleEnabled("parties")) screen.button("Invite to your party", Material.CAKE, p -> Screens.leave(p, "party invite " + name));
        screen.button("§cRemove friend", Material.BARRIER, p -> Dialogs.confirm(p, "Remove friend?", name + " will no longer be your friend.", "§cRemove",
                q -> Screens.run(q, "friend remove " + name, this::open), q -> friend(q, u)));
        screen.back(this::open).open(viewer);
    }

    private void requests(Player viewer) {
        FriendBook book = friends.book();
        Dialogs.Screen screen = Dialogs.screen("Friend requests");
        List<UUID> all = book.requestsTo(viewer.getUniqueId());
        if (all.isEmpty()) screen.text("No requests.");
        for (UUID u : all) screen.player(book.name(u), book.name(u), null, p -> request(p, book.name(u)));
        screen.back(this::open).open(viewer);
    }

    private void request(Player viewer, String name) {
        Dialogs.screen(name).text("Wants to be your friend.")
                .button("Accept", Material.LIME_DYE, p -> Screens.run(p, "friend accept " + name, this::open))
                .button("Decline", Material.RED_DYE, p -> Screens.run(p, "friend deny " + name, this::requests))
                .back(this::requests).open(viewer);
    }

    private void sent(Player viewer) {
        FriendBook book = friends.book();
        Dialogs.Screen screen = Dialogs.screen("Requests you sent").text("Click one to take it back.");
        for (UUID u : book.requestsFrom(viewer.getUniqueId())) {
            screen.player(book.name(u), book.name(u), null, p -> Dialogs.confirm(p, "Take the request back?", book.name(u) + " has not answered yet.", "Take it back",
                    q -> Screens.run(q, "friend remove " + book.name(u), this::open), this::sent));
        }
        screen.back(this::open).open(viewer);
    }
}
