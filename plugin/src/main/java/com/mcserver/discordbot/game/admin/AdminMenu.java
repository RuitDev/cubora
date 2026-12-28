package com.mcserver.discordbot.game.admin;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** {@code /admin}: what whoever runs the server needs most, in one place. Every button runs the command that does it, so the rights and the log stay the same. */
public final class AdminMenu implements CommandExecutor {

    public static final String PERMISSION = "cubora.admin";

    private final Predicate<String> running;
    private final Consumer<Player> serverSettings;

    public AdminMenu(Predicate<String> running, Consumer<Player> serverSettings) {
        this.running = running;
        this.serverSettings = serverSettings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) open(p);
        else Msg.info(sender, "Players open the admin menu with this in the game.");
        return true;
    }

    public void open(Player p) {
        if (!p.hasPermission(PERMISSION)) return;
        Dialogs.Screen screen = Dialogs.screen("Admin menu").columns(2);
        screen.button("Players", "Go to them, bring them, look into their items, freeze, kick or ban", Material.PLAYER_HEAD, this::players);
        if (allowed(p, "worlds", "cubora.worlds.admin")) screen.button("Game modes", "New modes and what is on in each", Material.GRASS_BLOCK, v -> v.performCommand("worlds"));
        screen.button("Time and weather", Material.CLOCK, this::sky);
        screen.button("My game mode", Material.DIAMOND_PICKAXE, this::mode);
        if (allowed(p, "staff", "cubora.staff.vanish")) screen.button("Vanish", "Nobody sees you until you press it again", Material.ENDER_EYE, v -> v.performCommand("vanish"));
        if (allowed(p, "troll", "cubora.troll")) screen.button("Trolls", Material.CREEPER_HEAD, v -> v.performCommand("troll"));
        if (p.hasPermission("cubora.settings")) screen.button("Server settings", Material.COMPARATOR, serverSettings);
        screen.open(p);
    }

    private boolean allowed(Player p, String module, String permission) {
        return running.test(module) && p.hasPermission(permission);
    }

    private void players(Player p) {
        Dialogs.Screen screen = Dialogs.screen("Players");
        Bukkit.getOnlinePlayers().stream().filter(o -> o != p && p.canSee(o)).limit(30).forEach(o -> screen.player(o.getName(), o.getName(), null, v -> player(v, o.getName())));
        if (Bukkit.getOnlinePlayers().size() < 2) screen.text("Nobody else is online.");
        screen.back(this::open).open(p);
    }

    private void player(Player p, String name) {
        Consumer<Player> again = v -> player(v, name);
        Dialogs.Screen screen = Dialogs.screen(name).columns(2);
        if (allowed(p, "adminutils", "cubora.adminutils.tpto")) screen.button("Go to them", Material.ENDER_PEARL, v -> v.performCommand("tpto " + name));
        if (allowed(p, "adminutils", "cubora.adminutils.tphere")) screen.button("Bring them here", Material.LEAD, v -> Screens.run(v, "tphere " + name, again));
        if (allowed(p, "adminutils", "cubora.adminutils.invsee")) screen.button("Their items", Material.CHEST, v -> v.performCommand("invsee " + name));
        if (allowed(p, "adminutils", "cubora.adminutils.heal")) screen.button("Heal", Material.GOLDEN_APPLE, v -> Screens.run(v, "heal " + name, again));
        if (allowed(p, "troll", "cubora.troll")) screen.button("Troll", Material.CREEPER_HEAD, v -> v.performCommand("troll " + name));
        if (allowed(p, "moderation", "cubora.freeze")) screen.button("Freeze or let go", Material.PACKED_ICE, v -> Screens.run(v, "freeze " + name, again));
        // Without the moderation module Minecraft's own commands do it.
        boolean ours = running.test("moderation");
        if (p.hasPermission(ours ? "cubora.kick" : "minecraft.command.kick")) screen.button("Kick", Material.LEATHER_BOOTS, v -> sure(v, "Kick " + name + "?", "They can come back.", "Kick", (ours ? "kick " : "minecraft:kick ") + name, again));
        if (p.hasPermission(ours ? "cubora.ban" : "minecraft.command.ban")) screen.button("Ban", Material.BARRIER, v -> sure(v, "Ban " + name + "?", "They can't join until you lift it.", "Ban", (ours ? "ban " : "minecraft:ban ") + name, again));
        screen.back(this::players).open(p);
    }

    private void sure(Player p, String title, String what, String yes, String command, Consumer<Player> no) {
        Dialogs.confirm(p, title, what, yes, v -> v.performCommand(command), no);
    }

    private void sky(Player p) {
        Dialogs.screen("Time and weather").columns(2)
                .button("Day", Material.SUNFLOWER, v -> vanilla(v, "time set day"))
                .button("Night", Material.BLACK_BED, v -> vanilla(v, "time set midnight"))
                .button("Clear sky", Material.LIGHT_BLUE_DYE, v -> vanilla(v, "weather clear"))
                .button("Rain", Material.WATER_BUCKET, v -> vanilla(v, "weather rain"))
                .button("Thunder", Material.LIGHTNING_ROD, v -> vanilla(v, "weather thunder"))
                .back(this::open).open(p);
    }

    private void vanilla(Player p, String command) {
        p.performCommand("minecraft:" + command);
        sky(p);
    }

    private void mode(Player p) {
        Dialogs.Screen screen = Dialogs.screen("My game mode");
        for (GameMode m : GameMode.values()) {
            String name = m.name().charAt(0) + m.name().substring(1).toLowerCase(java.util.Locale.ROOT);
            screen.button(p.getGameMode() == m ? name + " (now)" : name, icon(m), v -> {
                v.performCommand("minecraft:gamemode " + m.name().toLowerCase(java.util.Locale.ROOT));
                mode(v);
            });
        }
        screen.back(this::open).open(p);
    }

    private static Material icon(GameMode m) {
        return switch (m) {
            case SURVIVAL -> Material.IRON_SWORD;
            case CREATIVE -> Material.GRASS_BLOCK;
            case ADVENTURE -> Material.MAP;
            case SPECTATOR -> Material.ENDER_EYE;
        };
    }
}
