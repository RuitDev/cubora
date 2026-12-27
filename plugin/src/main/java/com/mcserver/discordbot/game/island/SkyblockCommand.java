package com.mcserver.discordbot.game.island;

import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * {@code /skyblock}, the one way to both games in the sky: One Block and an island of your own. Who comes the first time
 * chooses one of them or both; only what is switched on is offered. The choice is kept on the player. Main thread only.
 */
public final class SkyblockCommand implements CommandExecutor, TabCompleter {

    public static final String USE = "cubora.skyblock";

    private static final String ONEBLOCK = "oneblock";
    private static final String ISLAND = "island";
    private static final String BOTH = "both";

    private final WorldsModule worlds;
    private final IslandsModule islands;
    private final Predicate<String> running;
    private final NamespacedKey chosen;

    /** @param running whether a module runs */
    public SkyblockCommand(Plugin plugin, WorldsModule worlds, IslandsModule islands, Predicate<String> running) {
        this.worlds = worlds;
        this.islands = islands;
        this.running = running;
        this.chosen = new NamespacedKey(plugin, "skyblock_choice");
    }

    private boolean oneBlock() {
        return running.test("worlds") && running.test("oneblock") && !worlds.oneBlock().isEmpty();
    }

    private boolean island(Player p) {
        return running.test("islands") && islands.ready() && p.hasPermission(IslandsModule.USE);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can do this.");
            return true;
        }
        if (!p.hasPermission(USE)) {
            Msg.err(p, "You don't have permission.");
            return true;
        }
        boolean oneBlock = oneBlock();
        boolean island = island(p);
        if (!oneBlock && !island) {
            Msg.err(p, "Skyblock is not set up here yet.");
            if (p.hasPermission(WorldsModule.ADMIN)) Msg.info(p, "/worlds create oneblock or /worlds create skyblock");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String saved = p.getPersistentDataContainer().get(chosen, PersistentDataType.STRING);
        if (sub.equals(ONEBLOCK) || sub.equals(ISLAND)) go(p, sub);
        else if (!oneBlock || !island) go(p, oneBlock ? ONEBLOCK : ISLAND);
        else if (saved == null || sub.equals("choose")) menu(p, true);
        else if (saved.equals(BOTH)) menu(p, false);
        else {
            go(p, saved);
            Msg.info(p, "Want the other one? /skyblock choose");
        }
        return true;
    }

    /** Takes a player to one of the two, if it is still there. */
    private void go(Player p, String where) {
        if (where.equals(ONEBLOCK) && oneBlock()) worlds.go(p, worlds.oneBlock().get(0).id());
        else if (where.equals(ISLAND) && island(p)) islands.visitOwn(p);
        else Msg.err(p, "That is not set up here.");
    }

    private void keep(Player p, String choice) {
        p.getPersistentDataContainer().set(chosen, PersistentDataType.STRING, choice);
    }

    /** @param first what do you want to play, with "both"; otherwise the quick switch between the two */
    private void menu(Player p, boolean first) {
        MenuManager.open(p, player -> {
            MenuManager.Menu menu = new MenuManager.Menu(first ? "What do you want to play?" : "Where to?", 3);
            for (int slot = 0; slot < 27; slot++) {
                if (slot < 9 || slot >= 18 || slot % 9 == 0 || slot % 9 == 8) menu.set(slot, Items.make(Material.LIGHT_BLUE_STAINED_GLASS_PANE, " "), null);
            }
            button(menu, player, first ? 11 : 12, Material.GRASS_BLOCK, "§aOneBlock", "§7One block that comes back each time you break it.", ONEBLOCK);
            button(menu, player, first ? 13 : 14, Material.OAK_SAPLING, "§aSkyblock", "§7A small island in the sky that you make grow.", ISLAND);
            if (first) {
                menu.set(15, Items.make(Material.NETHER_STAR, "§dBoth", "§7Play both and switch whenever you like."), e -> {
                    keep(player, BOTH);
                    menu(player, false);
                });
            }
            menu.set(22, Items.make(Material.BARRIER, "§cClose"), e -> MenuManager.close(player));
            return menu;
        });
    }

    private void button(MenuManager.Menu menu, Player p, int slot, Material icon, String name, String about, String where) {
        List<String> lore = new ArrayList<>(List.of(about, "§eClick to go"));
        menu.set(slot, Items.make(icon, 1, name, lore), e -> {
            MenuManager.close(p);
            String saved = p.getPersistentDataContainer().get(chosen, PersistentDataType.STRING);
            if (!BOTH.equals(saved)) keep(p, where);
            go(p, where);
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? Lookup.matching(List.of(ONEBLOCK, ISLAND, "choose"), args) : List.of();
    }
}
