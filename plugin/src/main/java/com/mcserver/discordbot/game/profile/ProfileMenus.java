package com.mcserver.discordbot.game.profile;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.ProfileService;
import com.mcserver.discordbot.settings.SettingException;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * The {@code /profiles} screens: choose a profile, read every change it would make, then apply exactly what was
 * shown. The permission is checked again on every click that does something.
 */
final class ProfileMenus {

    private static final Map<String, Material> ICONS = Map.ofEntries(
            Map.entry("friends", Material.CAKE), Map.entry("creator", Material.SPYGLASS), Map.entry("lifesteal", Material.REDSTONE),
            Map.entry("survival", Material.OAK_SAPLING), Map.entry("hardcore", Material.WITHER_SKELETON_SKULL), Map.entry("creative", Material.BRICKS),
            Map.entry("factions", Material.IRON_SWORD), Map.entry("skyblock", Material.GRASS_BLOCK), Map.entry("prison", Material.IRON_BARS),
            Map.entry("minigames", Material.SLIME_BALL), Map.entry("events", Material.FIREWORK_ROCKET), Map.entry("roleplay", Material.PLAYER_HEAD),
            Map.entry("vanilla", Material.DIRT), Map.entry("custom", Material.CRAFTING_TABLE));

    private final ProfileService profiles;
    private final ProfileCommand command;

    ProfileMenus(ProfileService profiles, ProfileCommand command) {
        this.profiles = profiles;
        this.command = command;
    }

    void open(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Server profiles");
        for (ProfileService.Listing l : profiles.list()) {
            String about = l.profile().description() + (l.builtIn() ? "" : "\nVersion " + l.revision() + " by " + l.by());
            screen.button(l.profile().name(), about, l.builtIn() ? ICONS.getOrDefault(l.profile().id(), Material.BOOK) : Material.WRITABLE_BOOK, p -> preview(p, l.profile().id()));
        }
        screen.open(viewer);
    }

    private void preview(Player viewer, String id) {
        if (!allowed(viewer)) return;
        ProfileService.Plan plan;
        try {
            plan = profiles.plan(id);
        } catch (SettingException e) {
            Msg.err(viewer, e.getMessage());
            return;
        }
        show(viewer, plan);
    }

    private void show(Player viewer, ProfileService.Plan plan) {
        Dialogs.Screen screen = Dialogs.screen(plan.profile().name()).text(plan.profile().description());
        if (!plan.problems().isEmpty()) {
            screen.text("§cSolve this first:");
            plan.problems().forEach(screen::text);
        } else if (plan.changes().isEmpty()) screen.text("The server already matches.");
        else {
            screen.text(plan.changes().size() + " settings change. /profiles undo puts them back.");
            screen.button("Use this profile", Material.EMERALD_BLOCK, p -> {
                if (!allowed(p)) return;
                MenuManager.close(p);
                try {
                    command.apply(p, plan);
                } catch (SettingException x) {
                    Msg.err(p, x.getMessage());
                }
            });
        }
        if (!plan.changes().isEmpty() || !plan.skipped().isEmpty()) screen.button("See every change", Material.SPYGLASS, p -> changes(p, plan));
        screen.back(this::open).open(viewer);
    }

    private void changes(Player viewer, ProfileService.Plan plan) {
        Dialogs.Screen screen = Dialogs.screen("What changes");
        for (ProfileService.Change c : plan.changes()) screen.text(profiles.describe(c));
        for (String s : plan.skipped()) screen.text("Left out: " + s);
        screen.back(p -> show(p, plan)).open(viewer);
    }

    private static boolean allowed(Player player) {
        if (player.hasPermission(ProfileCommand.PERMISSION)) return true;
        Msg.err(player, "You don't have permission.");
        MenuManager.close(player);
        return false;
    }
}
