package com.mcserver.discordbot.game.clan;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.game.clan.ClanBook.Clan;
import com.mcserver.discordbot.game.clan.ClanBook.Flag;
import com.mcserver.discordbot.game.clan.ClanBook.Member;
import com.mcserver.discordbot.game.clan.ClanBook.Role;
import com.mcserver.discordbot.game.group.GroupMenus;
import com.mcserver.discordbot.game.group.Privacy;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The menu of /team. */
final class ClanMenus {

    private static final int DESCRIPTION = ClanRules.MAX_DESCRIPTION;

    private final ClansModule clans;
    private final SettingsService settings;
    private final Privacy privacy;

    ClanMenus(ClansModule clans, SettingsService settings, Privacy privacy) {
        this.clans = clans;
        this.settings = settings;
        this.privacy = privacy;
    }

    void open(Player p) {
        Clan c = clans.clanOf(p.getUniqueId());
        if (c == null) none(p);
        else home(p, c, c.member(p.getUniqueId()).role());
    }

    private static boolean online(Player p, UUID u) {
        Player on = Bukkit.getPlayer(u);
        return on != null && p.canSee(on);
    }

    /** False when the player left or lost this team while the screen was open; then they get the first one. */
    private boolean in(Player p, Clan c) {
        if (clans.clanOf(p.getUniqueId()) == c) return true;
        open(p);
        return false;
    }

    // ---- without a team

    private void none(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Team");
        for (Clan c : clans.invitations(viewer.getUniqueId())) screen.button("Invited to " + c.name, Material.WRITABLE_BOOK, p -> invitation(p, c));
        screen.button("Start a team", Material.WHITE_BANNER, this::start).button("All teams", Material.BOOKSHELF, p -> all(p, 0));
        GroupMenus.privacy(screen, viewer, privacy, this::open, Privacy.Choice.CLAN_INVITES);
        screen.open(viewer);
    }

    private void start(Player viewer) {
        Dialogs.screen("Start a team").field("name", "Name", "").field("tag", "Short tag (optional)", "").submit("Start", Material.LIME_DYE, (p, v) -> {
            String name = word(v.get("name"));
            if (name.isEmpty()) start(p);
            else Screens.run(p, ("team create " + name + " " + word(v.get("tag"))).strip(), this::open);
        }).back(this::open).open(viewer);
    }

    /** One word, because a name is one word in the command. */
    private static String word(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", "_");
    }

    private void invitation(Player viewer, Clan c) {
        about(Dialogs.screen(c.name), c)
                .button("Join", Material.LIME_DYE, p -> Screens.run(p, "team join " + c.name, this::open))
                .button("Decline", Material.RED_DYE, p -> Screens.run(p, "team deny " + c.name, this::open))
                .back(this::open).open(viewer);
    }

    private String line(Clan c) {
        return (settings.getBoolean("clans.levels") ? "Level " + clans.level(c) + ", " + c.kills + " kills, " : "") + c.members().size() + " of " + clans.room(c) + " members";
    }

    private Dialogs.Screen about(Dialogs.Screen screen, Clan c) {
        if (!c.description.isEmpty()) screen.text(c.description);
        return screen.text(line(c));
    }

    private void all(Player viewer, int page) {
        List<Clan> teams = clans.book().ranked(ClanBook.Sort.LEVEL);
        Dialogs.Screen screen = Dialogs.screen("All teams");
        if (teams.isEmpty()) screen.text("There are no teams yet.");
        Screens.list(screen, teams, page, c -> screen.button("[" + c.tag + "] " + c.name, line(c), c.is(Flag.OPEN) ? Material.LIME_BANNER : Material.WHITE_BANNER, p -> look(p, c, page)), to -> all(viewer, to));
        screen.back(this::open).open(viewer);
    }

    private void look(Player viewer, Clan c, int page) {
        Dialogs.Screen screen = about(Dialogs.screen("[" + c.tag + "] " + c.name), c);
        if (clans.clanOf(viewer.getUniqueId()) == null) {
            if (c.is(Flag.OPEN)) screen.button("Join", Material.LIME_DYE, p -> Screens.run(p, "team join " + c.name, this::open));
            else screen.text("You need an invitation to join.");
        }
        screen.back(p -> all(p, page)).open(viewer);
    }

    // ---- the team

    private void home(Player viewer, Clan c, Role role) {
        Dialogs.Screen screen = about(Dialogs.screen("[" + c.tag + "] " + c.name), c);
        if (settings.getInt("clans.homes") > 0) screen.button("Team homes", Material.RED_BED, p -> homes(p, c));
        screen.button("Members", Material.ARMOR_STAND, p -> members(p, c, 0));
        if (role.manages()) screen.button("Invite someone", Material.EMERALD, p -> Screens.player(p, "Invite to the team", "Invite", o -> clans.clanOf(o.getUniqueId()) == null,
                (q, name) -> Screens.run(q, "team invite " + name, this::open), this::open));
        if (settings.getBoolean("clans.bank") && settings.isModuleEnabled("economy")) screen.button("Bank: " + clans.money(c.bank(Realm.at(viewer.getUniqueId()))), Material.GOLD_INGOT, p -> bank(p, c));
        if (settings.getBoolean("clans.chat")) screen.button("Team chat on or off", Material.PAPER, p -> Screens.leave(p, "team chat"));
        screen.button("All teams", Material.BOOKSHELF, p -> all(p, 0));
        screen.button("Latest news", "Shown in chat.", Material.BOOK, p -> Screens.leave(p, "team log"));
        if (role == Role.LEADER) screen.button("Team settings", Material.COMPARATOR, p -> settings(p, c));
        else {
            GroupMenus.privacy(screen, viewer, privacy, this::open, Privacy.Choice.CLAN_INVITES);
            screen.button("§cLeave the team", Material.OAK_DOOR, p -> Dialogs.confirm(p, "Leave the team?", "You need a new invitation to come back.", "§cLeave",
                    q -> Screens.run(q, "team leave", this::open), this::open));
        }
        screen.open(viewer);
    }

    private static String role(Role r) {
        return r == Role.LEADER ? "Leader" : r == Role.OFFICER ? "Officer" : "Member";
    }

    private void members(Player viewer, Clan c, int page) {
        if (!in(viewer, c)) return;
        List<Member> all = new ArrayList<>(c.members());
        all.sort(Comparator.comparing(Member::role).reversed().thenComparing(m -> m.name().toLowerCase(Locale.ROOT)));
        Dialogs.Screen screen = Dialogs.screen("Members");
        Screens.list(screen, all, page, m -> screen.player(GroupMenus.name(m.name(), online(viewer, m.uuid())), m.name(), role(m.role()), p -> member(p, c, m.uuid())), to -> members(viewer, c, to));
        screen.back(this::open).open(viewer);
    }

    private void member(Player viewer, Clan c, UUID u) {
        if (!in(viewer, c)) return;
        Member them = c.member(u);
        if (them == null) {
            members(viewer, c, 0);
            return;
        }
        String name = them.name();
        Role mine = c.member(viewer.getUniqueId()).role();
        boolean officer = them.role() == Role.OFFICER;
        boolean below = mine.manages() && them.role().compareTo(mine) < 0;
        Dialogs.Screen screen = Dialogs.screen(name).text(role(them.role()) + (online(viewer, u) ? ", online" : ", offline"));
        if (below && mine == Role.LEADER) {
            screen.button(officer ? "Make member" : "Make officer", officer ? null : "Officers invite, kick and set team homes.", officer ? Material.LEATHER_HELMET : Material.IRON_HELMET,
                    p -> Screens.run(p, "team " + (officer ? "demote " : "promote ") + name, q -> member(q, c, u)));
            screen.button("Make leader", Material.GOLDEN_HELMET, p -> Dialogs.confirm(p, "New leader?", name + " will lead the team and you become an officer.", "Make leader", q -> {
                clans.confirmed(q, "leader " + u);
                Screens.run(q, "team leader " + name, this::open);
            }, q -> member(q, c, u)));
        }
        if (below) screen.button("§cKick from the team", Material.BARRIER, p -> Dialogs.confirm(p, "Kick from the team?", name + " has to leave the team.", "§cKick",
                q -> Screens.run(q, "team kick " + name, r -> members(r, c, 0)), q -> member(q, c, u)));
        screen.back(p -> members(p, c, 0)).open(viewer);
    }

    // ---- homes and money

    private void homes(Player viewer, Clan c) {
        if (!in(viewer, c)) return;
        Dialogs.Screen screen = Dialogs.screen("Team homes");
        if (c.homes.isEmpty()) screen.text("Your team has no home yet.");
        for (String home : c.homes.keySet()) screen.button(home, Material.RED_BED, p -> Screens.leave(p, "team home " + home));
        if (c.member(viewer.getUniqueId()).role().manages()) {
            screen.button("New home here", Material.EMERALD, p -> Screens.type(p, "New team home", null, "Name", c.homes.isEmpty() ? "home" : "", 24, "Set home here",
                    (q, name) -> Screens.run(q, ("team sethome " + word(name)).strip(), r -> homes(r, c)), q -> homes(q, c)));
            if (!c.homes.isEmpty()) screen.button("§cRemove a home", Material.BARRIER, p -> removeHome(p, c));
        }
        screen.back(this::open).open(viewer);
    }

    private void removeHome(Player viewer, Clan c) {
        if (!in(viewer, c)) return;
        Dialogs.Screen screen = Dialogs.screen("Remove which home?");
        for (String home : c.homes.keySet()) screen.button(home, Material.RED_BED, p -> Dialogs.confirm(p, "Remove " + home + "?", "Nobody in the team can teleport there any more.", "§cRemove",
                q -> Screens.run(q, "team delhome " + home, r -> homes(r, c)), q -> homes(q, c)));
        screen.back(p -> homes(p, c)).open(viewer);
    }

    private void bank(Player viewer, Clan c) {
        if (!in(viewer, c)) return;
        Dialogs.Screen screen = Dialogs.screen("Team bank").text("In the bank: " + clans.money(c.bank(Realm.at(viewer.getUniqueId())))).field("amount", "Amount", "100")
                .submit("Put in", Material.LIME_DYE, (p, v) -> Screens.run(p, "team deposit " + word(v.get("amount")), q -> bank(q, c)));
        if (ClansModule.mayWithdraw(c, c.member(viewer.getUniqueId()).role())) {
            screen.submit("Take out", Material.ORANGE_DYE, (p, v) -> Screens.run(p, "team withdraw " + word(v.get("amount")), q -> bank(q, c)));
        }
        screen.back(this::open).open(viewer);
    }

    // ---- what the leader decides

    private static String label(Flag f) {
        return switch (f) {
            case OPEN -> "Anyone can join";
            case FRIENDLY_FIRE -> "Members can hurt each other";
            case OFFICER_BANK -> "Officers take money from the bank";
        };
    }

    private void settings(Player viewer, Clan c) {
        if (!in(viewer, c)) return;
        Dialogs.Screen screen = Dialogs.screen("Team settings");
        for (Flag f : Flag.values()) {
            boolean on = c.is(f);
            screen.toggle(label(f), on, p -> Screens.run(p, "team set " + f.key() + (on ? " off" : " on"), q -> settings(q, c)));
        }
        screen.button("Tag: " + c.tag, Material.NAME_TAG, p -> Screens.type(p, "Team tag", null, "The short name before the team's name", c.tag, 16, "Save",
                (q, tag) -> Screens.run(q, "team tag " + word(tag), r -> settings(r, c)), q -> settings(q, c)));
        screen.button("Description", c.description, Material.WRITABLE_BOOK, p -> Screens.type(p, "Team description", null, "What others read about your team", c.description, DESCRIPTION, "Save",
                (q, text) -> Screens.run(q, "team describe " + text, r -> settings(r, c)), q -> settings(q, c)));
        GroupMenus.privacy(screen, viewer, privacy, p -> settings(p, c), Privacy.Choice.CLAN_INVITES);
        screen.button("§cEnd the team", Material.TNT, p -> Dialogs.confirm(p, "End the team?", "This ends the team for all its members.", "§cEnd the team", q -> {
            clans.confirmed(q, "disband " + c.id);
            Screens.leave(q, "team disband");
        }, q -> settings(q, c)));
        screen.columns(1).back(this::open).open(viewer);
    }
}
