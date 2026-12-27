package com.mcserver.discordbot.game.home;

import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /sethome /home /homes /delhome /renamehome. */
public final class HomeCommands implements CommandExecutor, TabCompleter {

    private static final String DEFAULT_NAME = "home";

    private final GameConfig config;
    private final HomeStore homes;
    private final TeleportService teleports;
    private final RankManager ranks;

    public HomeCommands(GameConfig config, HomeStore homes, TeleportService teleports, RankManager ranks) {
        this.config = config;
        this.homes = homes;
        this.teleports = teleports;
        this.ranks = ranks;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players have homes.");
            return true;
        }
        if (!config.homesEnabled()) {
            Msg.err(player, "Homes are turned off on this server.");
            return true;
        }
        if (!homes.isLoaded(player.getUniqueId())) {
            Msg.info(player, "Your homes are still loading - try again in a second.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "sethome" -> setHome(player, args);
            case "home" -> home(player, args);
            case "homes" -> list(player);
            case "delhome" -> delHome(player, args);
            case "renamehome" -> renameHome(player, args);
            default -> { return false; }
        }
        return true;
    }

    /**
     * How many homes this player may have; -1 = unlimited. The base is their rank's {@code homes} (or
     * {@code homes.default-limit}); {@code cubora.homes.<n>} and {@code cubora.homes.unlimited} count when higher.
     */
    public int limitFor(Player player) {
        List<String> held = new ArrayList<>();
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (info.getValue()) held.add(info.getPermission());
        }
        return HomeStore.resolveLimit(ranks.homeBase(player, Math.max(0, config.integer("homes.default-limit", 3))),
                player.hasPermission("cubora.homes.unlimited"), held);
    }

    private void setHome(Player player, String[] args) {
        String name = args.length > 0 ? args[0] : DEFAULT_NAME;
        if (!Names.isValid(name)) {
            Msg.err(player, "Home names can use letters, numbers, - and _ (up to 24 characters).");
            return;
        }
        World world = player.getWorld();
        for (String blocked : config.strings("homes.blocked-worlds")) {
            if (blocked.equalsIgnoreCase(world.getName()) && !player.hasPermission("cubora.homes.bypass-worlds")) {
                Msg.err(player, "You can't set homes in this world.");
                return;
            }
        }
        UUID uuid = player.getUniqueId();
        boolean exists = homes.findKey(uuid, name) != null;
        int limit = limitFor(player);
        if (!exists && limit != -1 && homes.count(uuid) >= limit) {
            Msg.err(player, limit == 0
                    ? "You aren't allowed to set homes on this server."
                    : "You've used all " + limit + " of your homes. Remove one with /delhome <name>"
                            + " or move an existing one by using its name.");
            return;
        }
        homes.set(uuid, name, SavedLocation.of(player.getLocation()));
        String used = limit == -1 ? "" : " (" + homes.count(uuid) + "/" + limit + ")";
        Msg.ok(player, exists ? "Moved home '" + name + "' here." + used : "Home '" + name + "' set." + used);
    }

    private void home(Player player, String[] args) {
        UUID uuid = player.getUniqueId();
        List<String> names = homes.names(uuid);
        if (names.isEmpty()) {
            Msg.err(player, "You have no homes yet. Set one with /sethome [name].");
            return;
        }
        String name;
        if (args.length > 0) {
            name = args[0];
        } else if (names.size() == 1) {
            name = names.get(0);
        } else if (homes.findKey(uuid, DEFAULT_NAME) != null) {
            name = DEFAULT_NAME;
        } else {
            list(player);
            return;
        }
        String key = homes.findKey(uuid, name);
        if (key == null) {
            Msg.err(player, "No home called '" + name + "'. Yours: " + String.join(", ", names) + ".");
            return;
        }
        goHome(player, key);
    }

    private void goHome(Player player, String key) {
        SavedLocation saved = homes.get(player.getUniqueId(), key);
        if (saved == null) return;
        teleports.teleport(player, saved.toLocation(), "home", "home '" + key + "'", true, null);
    }

    private void list(Player player) {
        UUID uuid = player.getUniqueId();
        List<String> names = homes.names(uuid);
        if (config.bool("homes.gui", true)) {
            openMenu(player, 0);
            return;
        }
        if (names.isEmpty()) {
            Msg.err(player, "You have no homes yet. Set one with /sethome [name].");
            return;
        }
        int limit = limitFor(player);
        Component line = Component.text(Msg.tr(player, "Homes") + " (" + names.size() + (limit == -1 ? "" : "/" + limit) + "): ", NamedTextColor.GRAY);
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i);
            line = line.append(Component.text(n, NamedTextColor.AQUA).clickEvent(ClickEvent.runCommand("/home " + n)));
            if (i < names.size() - 1) line = line.append(Component.text(", ", NamedTextColor.DARK_GRAY));
        }
        player.sendMessage(line);
    }

    private void openMenu(Player viewer, int page) {
        List<String> names = homes.names(viewer.getUniqueId());
        int limit = limitFor(viewer);
        Dialogs.Screen screen = Dialogs.screen("Homes").text(limit == -1 ? "Homes: " + names.size() : "Homes: " + names.size() + " of " + limit);
        Screens.list(screen, names, page, name -> screen.button(name, icon(homes.get(viewer.getUniqueId(), name)), p -> {
            MenuManager.close(p);
            goHome(p, name);
        }), to -> openMenu(viewer, to));
        if (limit == -1 || names.size() < limit) screen.button("New home here", Material.EMERALD, p -> Screens.type(p, "New home", null, "Name", names.isEmpty() ? DEFAULT_NAME : "", 24, "Set home here", (q, name) -> {
            if (homes.findKey(q.getUniqueId(), name) != null) Msg.err(q, "You already have a home called '" + name + "'.");
            else setHome(q, new String[] {name});
            openMenu(q, 0);
        }, q -> openMenu(q, 0)));
        if (!names.isEmpty()) screen.button("Change homes", Material.WRITABLE_BOOK, p -> openChange(p, 0));
        screen.open(viewer);
    }

    private static Material icon(SavedLocation where) {
        World w = where == null ? null : org.bukkit.Bukkit.getWorld(where.world());
        if (w == null) return Material.BARRIER;
        return switch (w.getEnvironment()) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.RED_BED;
        };
    }

    private void openChange(Player viewer, int page) {
        Dialogs.Screen screen = Dialogs.screen("Change which home?");
        Screens.list(screen, homes.names(viewer.getUniqueId()), page, name -> screen.button(name, icon(homes.get(viewer.getUniqueId(), name)), p -> openHome(p, name)), to -> openChange(viewer, to));
        screen.back(p -> openMenu(p, 0)).open(viewer);
    }

    private void openHome(Player viewer, String name) {
        SavedLocation where = homes.get(viewer.getUniqueId(), name);
        if (where == null) {
            openMenu(viewer, 0);
            return;
        }
        Dialogs.screen(name).text(where.describe())
                .button("Rename", Material.NAME_TAG, p -> Screens.type(p, "Rename " + name, null, "Name", name, 24, "Save", (q, to) -> {
                    renameHome(q, new String[] {name, to});
                    openChange(q, 0);
                }, q -> openHome(q, name)))
                .button("Move it here", Material.ENDER_PEARL, p -> Dialogs.confirm(p, "Move " + name + "?", "The home will be where you stand now.", "Move it here", q -> {
                    setHome(q, new String[] {name});
                    openMenu(q, 0);
                }, q -> openHome(q, name)))
                .button("§cDelete", Material.BARRIER, p -> Dialogs.confirm(p, "Delete " + name + "?", where.describe(), "§cDelete", q -> {
                    delHome(q, new String[] {name});
                    openMenu(q, 0);
                }, q -> openHome(q, name)))
                .back(p -> openChange(p, 0)).open(viewer);
    }

    private void delHome(Player player, String[] args) {
        if (args.length == 0) {
            Msg.err(player, "Usage: /delhome <name>");
            return;
        }
        String key = homes.findKey(player.getUniqueId(), args[0]);
        if (key == null || !homes.delete(player.getUniqueId(), key)) {
            Msg.err(player, "No home called '" + args[0] + "'.");
            return;
        }
        Msg.ok(player, "Deleted home '" + key + "'.");
    }

    private void renameHome(Player player, String[] args) {
        if (args.length < 2) {
            Msg.err(player, "Usage: /renamehome <old> <new>");
            return;
        }
        if (!Names.isValid(args[1])) {
            Msg.err(player, "Home names can use letters, numbers, - and _ (up to 24 characters).");
            return;
        }
        UUID uuid = player.getUniqueId();
        String key = homes.findKey(uuid, args[0]);
        if (key == null) {
            Msg.err(player, "No home called '" + args[0] + "'.");
            return;
        }
        if (!homes.rename(uuid, key, args[1])) {
            Msg.err(player, "You already have a home called '" + args[1] + "'.");
            return;
        }
        Msg.ok(player, "Renamed '" + key + "' to '" + args[1] + "'.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return List.of();
        String name = command.getName().toLowerCase(Locale.ROOT);
        boolean takesName = name.equals("home") || name.equals("delhome") || name.equals("renamehome") || name.equals("sethome");
        if (!takesName || args.length != 1) return List.of();
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String h : homes.names(player.getUniqueId())) if (h.toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(h);
        return out;
    }
}
