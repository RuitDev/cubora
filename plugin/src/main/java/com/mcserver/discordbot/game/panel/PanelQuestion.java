package com.mcserver.discordbot.game.panel;

import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Asks the owner once whether players should see the panel at the side of their screen: the first time somebody joins
 * who may change settings. The answer is the ordinary command. Not a module, and gone once it has asked.
 */
public final class PanelQuestion implements Listener {

    private static final long AFTER_TICKS = 12 * 20;

    private final Plugin plugin;
    private final SettingsService settings;
    private final NamespacedKey asked;

    public PanelQuestion(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.asked = new NamespacedKey(plugin, "panel_asked");
    }

    /** That it was asked is kept with the server's first world. */
    public boolean open() {
        return !Bukkit.getWorlds().get(0).getPersistentDataContainer().has(asked, PersistentDataType.BYTE);
    }

    /** Somebody was asked, here or in {@code /setup}. */
    public void done() {
        Bukkit.getWorlds().get(0).getPersistentDataContainer().set(asked, PersistentDataType.BYTE, (byte) 1);
        HandlerList.unregisterAll(this);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        later(e.getPlayer());
    }

    @EventHandler
    public void onWorld(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        later(e.getPlayer());
    }

    /** Not in the lobby: there somebody chooses what to play first. */
    private void later(Player who) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> Screens.question(who, () -> who.hasPermission("cubora.settings") && open()
                && !who.getWorld().getName().equals(com.mcserver.discordbot.game.mode.ModeWorlds.hub()), () -> ask(who)), AFTER_TICKS);
    }

    private void ask(Player p) {
        done();
        boolean on = settings.isModuleEnabled("panel");
        if (Screens.asks(p)) {
            Dialogs.screen("A panel at the right side?").text("It shows players their name, world and more. Everybody can hide it with /panel.")
                    .button(on ? "Keep it" : "Yes, show it", Material.LIME_DYE, q -> q.performCommand("settings set panel.enabled on"))
                    .button(on ? "Take it away" : "No, thanks", Material.GRAY_DYE, q -> q.performCommand("settings set panel.enabled off"))
                    .closeLabel("Decide later").open(p);
            return;
        }
        Msg.info(p, on ? "Players see a small panel at the right side of the screen, with their name, world and more. Do you want to keep it?"
                : "Do you want a small panel at the right side of the screen, with the player's name, world and more?");
        if (Clickable.mustType(p)) {
            Msg.info(p, "Type /settings set panel.enabled on or /settings set panel.enabled off.");
        } else {
            p.sendMessage(Component.text("            ").append(button(p, on ? "[Keep it]" : "[Yes, show it]", NamedTextColor.GREEN, "on"))
                    .append(Component.text("  ")).append(button(p, on ? "[Take it away]" : "[No, thanks]", NamedTextColor.RED, "off")));
        }
        Msg.info(p, "Title, colour and lines can be changed in /settings. Every player can hide it with /panel.");
    }

    private static Component button(Player p, String label, NamedTextColor colour, String value) {
        String command = "/settings set panel.enabled " + value;
        return Component.text(Msg.tr(p, label), colour, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(command)));
    }
}
