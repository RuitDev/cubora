package com.mcserver.discordbot.game.party;

import com.mcserver.discordbot.game.group.GroupMenus;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.party.PartyBook.Party;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.UUID;

/** The menu of /party. */
final class PartyMenus {

    private final PartiesModule parties;
    private final SettingsService settings;
    private final Privacy privacy;

    PartyMenus(PartiesModule parties, SettingsService settings, Privacy privacy) {
        this.parties = parties;
        this.settings = settings;
        this.privacy = privacy;
    }

    void open(Player p) {
        Party party = parties.of(p.getUniqueId());
        if (party == null) none(p);
        else members(p, party);
    }

    private void none(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Party");
        for (Party in : parties.invitations(viewer.getUniqueId())) {
            String leader = in.members().get(in.leader());
            screen.player("Invited by " + leader, leader, null, p -> invitation(p, leader, in.members().size()));
        }
        screen.button("Start a party", Material.CAKE, p -> Screens.run(p, "party create", this::open));
        GroupMenus.privacy(screen, viewer, privacy, this::open, Privacy.Choice.PARTY_INVITES);
        screen.open(viewer);
    }

    private void invitation(Player viewer, String leader, int members) {
        Dialogs.screen("Party of " + leader).text("Members: " + members)
                .button("Join", Material.LIME_DYE, p -> Screens.run(p, "party join " + leader, this::open))
                .button("Decline", Material.RED_DYE, p -> Screens.run(p, "party deny " + leader, this::open))
                .back(this::open).open(viewer);
    }

    private void members(Player viewer, Party party) {
        boolean leads = party.leads(viewer.getUniqueId());
        Dialogs.Screen screen = Dialogs.screen("Your party");
        if (leads) screen.button("Invite someone", Material.EMERALD, p -> Screens.player(p, "Invite to the party", "Invite", o -> parties.of(o.getUniqueId()) != party,
                (q, name) -> Screens.run(q, "party invite " + name, this::open), this::open));
        if (settings.getBoolean("parties.teleport")) {
            if (leads) screen.button("Call everyone here", Material.BELL, p -> Screens.leave(p, "party summon"));
            else screen.button("Go to the leader", "Works after the leader called everyone.", Material.ENDER_PEARL, p -> Screens.leave(p, "party come"));
        }
        if (settings.getBoolean("parties.chat")) screen.button("Party chat on or off", Material.PAPER, p -> Screens.leave(p, "party chat"));
        party.members().forEach((u, name) -> {
            boolean on = Bukkit.getPlayer(u) != null;
            screen.player(party.leads(u) ? name + " (leader)" : GroupMenus.name(name, on), name, on ? "Online" : "Offline", p -> {
                if (u.equals(p.getUniqueId())) open(p);
                else member(p, party, u, name);
            });
        });
        GroupMenus.privacy(screen, viewer, privacy, this::open, Privacy.Choice.PARTY_INVITES);
        screen.button("§cLeave the party", Material.OAK_DOOR, p -> goodbye(p, party)).columns(1).open(viewer);
    }

    private void goodbye(Player viewer, Party party) {
        boolean leads = party.leads(viewer.getUniqueId()) && party.members().size() > 1;
        Dialogs.Screen screen = Dialogs.screen("Leave the party?");
        if (leads) screen.text("Somebody else will lead the party.");
        screen.button("§cLeave", Material.OAK_DOOR, p -> Screens.run(p, "party leave", this::open));
        if (leads) screen.button("§cEnd the party for everyone", Material.TNT, p -> Screens.run(p, "party disband", this::open));
        screen.back(this::open).open(viewer);
    }

    private void member(Player viewer, Party party, UUID u, String name) {
        if (parties.of(u) != party || parties.of(viewer.getUniqueId()) != party) {
            open(viewer);
            return;
        }
        boolean on = Bukkit.getPlayer(u) != null;
        Dialogs.Screen screen = Dialogs.screen(name).text(on ? "Online" : "Offline");
        if (on && settings.getBoolean("parties.teleport")) screen.button("Teleport", Material.ENDER_PEARL, p -> Screens.leave(p, "party tp " + name));
        if (party.leads(viewer.getUniqueId())) {
            screen.button("Make leader", Material.GOLDEN_HELMET, p -> Dialogs.confirm(p, "New leader?", name + " will lead the party.", "Make leader",
                    q -> Screens.run(q, "party leader " + name, this::open), q -> member(q, party, u, name)));
            screen.button("§cRemove from the party", Material.BARRIER, p -> Dialogs.confirm(p, "Remove from the party?", name + " has to leave the party.", "§cRemove",
                    q -> Screens.run(q, "party kick " + name, this::open), q -> member(q, party, u, name)));
        }
        screen.back(this::open).open(viewer);
    }
}
