package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.util.Msg;
import net.dv8tion.jda.api.JDA;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Optionally only lets in who has linked a Discord account ({@code accounts.require-link}, off by default). Whoever has not
 * gets a code on the screen to send to the bot, then joins again. Operators always get in, so nobody can be locked out of
 * their own server.
 */
public final class LinkGate implements Listener {

    private final LinkStore links;
    private final BooleanSupplier wanted;
    private final Supplier<JDA> jda;

    public LinkGate(LinkStore links, BooleanSupplier wanted, Supplier<JDA> jda) {
        this.links = links;
        this.wanted = wanted;
        this.jda = jda;
    }

    /** Not on the main thread, so asking the database is fine here. After the bans and the other doors. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || !wanted.getAsBoolean()) return;
        if (links.getDiscordId(e.getUniqueId()) != null || Bukkit.getOfflinePlayer(e.getUniqueId()).isOp()) return;
        JDA bot = jda.get();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) {
            refuse(e, Msg.tr(null, "The Discord bot is not connected yet. Please try again in a minute."));
            return;
        }
        links.recordPlayer(e.getUniqueId(), e.getName());
        refuse(e, Msg.tr(null, "Link your Discord account to join. Send this code to the bot in a direct message, then join again:")
                + " " + links.createLinkCode(e.getUniqueId()) + " (@" + bot.getSelfUser().getName() + ")");
    }

    private static void refuse(AsyncPlayerPreLoginEvent e, String why) {
        e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, Component.text(why));
    }
}
