package com.mcserver.discordbot.game.promo;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Map;

/**
 * Where Cubora can be found: {@code /youtube}, {@code /tiktok}, {@code /instagram}, {@code /discord} and
 * {@code /github}, a line under the player list, and one line on somebody's first visit. Not a module. A command of
 * the same name from another plugin wins over these.
 */
public final class Promo implements CommandExecutor, Listener {

    public static final String MADE_WITH = "Made with Cubora. Like it? Star it: github.com/RuitDev/cubora";

    private static final Map<String, String> LINKS = Map.of(
            "youtube", "https://www.youtube.com/@getcubora",
            "tiktok", "https://www.tiktok.com/@getcubora",
            "instagram", "https://www.instagram.com/getcubora",
            "discord", "https://discord.gg/YEbB3juR5r",
            "github", "https://github.com/RuitDev/cubora");

    public static final Iterable<String> COMMANDS = LINKS.keySet();

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        sender.sendMessage(line("Cubora on " + command.getName() + ": ", LINKS.get(command.getName())));
        if (command.getName().equals("github")) sender.sendMessage(Component.text("Like Cubora? A star helps others find it.", NamedTextColor.YELLOW));
        return true;
    }

    private static Component line(String before, String url) {
        return Component.text(before, NamedTextColor.GRAY)
                .append(Component.text(url, NamedTextColor.GREEN).clickEvent(ClickEvent.openUrl(url)));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Another plugin that writes under the player list keeps its own text.
        if (player.playerListFooter() == null) player.sendPlayerListFooter(line("Made with Cubora. Like it? Star it: ", "github.com/RuitDev/cubora"));
    }
}
