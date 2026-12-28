package com.mcserver.discordbot.game.prefs;

import com.mcserver.discordbot.game.admin.AdminMenu;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.promo.Promo;
import com.mcserver.discordbot.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The player's {@code /settings}: buttons that are ON or OFF, in categories where there are several of a kind. A switch only shows while
 * the module behind it is on. Managers also get a button to the server's settings.
 */
public final class PlayerSettings implements Listener {

    private record Switch(String key, String label, String module) { }

    private record Category(String name, Material icon, List<Switch> switches, String command, String module) { }

    private static final List<Category> CATEGORIES = List.of(
            new Category("Chat", Material.OAK_SIGN, List.of(new Switch(Prefs.CHAT, "Public chat", null)), null, null),
            new Category("Notifications", Material.BELL, List.of(
                    new Switch(Prefs.PAY_ALERTS, "Pay alerts", "economy"),
                    new Switch(Prefs.AUCTION_ALERTS, "Auction alerts", "auction"),
                    new Switch(Prefs.ORDER_ALERTS, "Order alerts", "orders"),
                    new Switch(Prefs.SOUNDS, "Notification sounds", null)), null, null),
            new Category("Teleports", Material.ENDER_PEARL, List.of(new Switch(Prefs.TPA, "Teleport requests", "tpa")), null, null),
            new Category("Economy", Material.EMERALD, List.of(new Switch(Prefs.PAYMENTS, "Receive payments", "economy")), null, null),
            new Category("Gameplay", Material.IRON_PICKAXE, List.of(new Switch(Prefs.VEIN_MINER, "Vein miner", "veinminer")), null, null),
            new Category("Scoreboard", Material.PAPER, List.of(), "panel", "panel"));

    private final SettingsService settings;
    private final Consumer<Player> serverSettings;
    private final Predicate<Player> manages;

    public PlayerSettings(SettingsService settings, Predicate<Player> manages, Consumer<Player> serverSettings) {
        this.settings = settings;
        this.manages = manages;
        this.serverSettings = serverSettings;
    }

    public void open(Player player) {
        Dialogs.Screen screen = Dialogs.screen("Settings");
        for (Category c : CATEGORIES) {
            if (c.command != null) {
                if (settings.isModuleEnabled(c.module) && player.hasPermission("cubora." + c.command)) {
                    screen.button(c.name + " on or off", c.icon, p -> p.performCommand(c.command));
                }
            } else if (shown(c).size() == 1) {
                add(screen, player, shown(c).get(0), this::open);
            } else if (!shown(c).isEmpty()) {
                screen.button(c.name, c.icon, p -> open(p, c));
            }
        }
        if (player.hasPermission(AdminMenu.PERMISSION)) screen.button("Admin menu", Material.GOLDEN_HELMET, p -> p.performCommand("admin"));
        if (manages.test(player)) screen.button("Server settings", Material.COMPARATOR, p -> {
            if (manages.test(p)) serverSettings.accept(p);
        });
        screen.text(Promo.MADE_WITH).open(player);
    }

    private List<Switch> shown(Category category) {
        List<Switch> out = new ArrayList<>();
        for (Switch s : category.switches) if (s.module == null || settings.isModuleEnabled(s.module)) out.add(s);
        return out;
    }

    private void open(Player player, Category category) {
        Dialogs.Screen screen = Dialogs.screen(category.name);
        for (Switch s : shown(category)) add(screen, player, s, p -> open(p, category));
        screen.back(this::open).open(player);
    }

    private static void add(Dialogs.Screen screen, Player player, Switch s, Consumer<Player> again) {
        boolean on = Prefs.on(player.getUniqueId(), s.key);
        screen.toggle(s.label, on, p -> {
            Prefs.set(p.getUniqueId(), s.key, !on);
            again.accept(p);
        });
    }

    /** Whoever switched public chat off reads nobody else's lines. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        event.viewers().removeIf(viewer -> viewer instanceof Player p && p != event.getPlayer() && !Prefs.on(p.getUniqueId(), Prefs.CHAT));
    }
}
