package com.mcserver.discordbot.game.util;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Duration;

/** Chat output in one consistent style, and the one place where a text is swapped for the owner's wording or language. */
public final class Msg {

    private static final String PREFIX = "§8[§bCubora§8] ";

    /** Set by the language module while it runs. */
    public interface Wording {
        /** {@code to} is who reads it, or null when nobody in particular does. */
        String say(CommandSender to, String text);

        /** What stands before a line; may be empty. */
        String prefix();
    }

    private static volatile Wording wording;

    private Msg() { }

    public static void wording(Wording now) {
        wording = now;
    }

    /** The text as {@code to} should read it. */
    public static String tr(CommandSender to, String text) {
        Wording w = wording;
        return w == null ? text : w.say(to, text);
    }

    public static void ok(CommandSender to, String text) {
        line(to, "§a", text);
    }

    public static void info(CommandSender to, String text) {
        line(to, "§7", text);
    }

    public static void err(CommandSender to, String text) {
        line(to, "§c", text);
    }

    /** Large on the screen for a few seconds: where somebody is and what to do there. */
    public static void hint(Player to, String title, String text) {
        LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
        to.showTitle(Title.title(legacy.deserialize("§b" + tr(to, title)), legacy.deserialize("§e" + tr(to, text)),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(5), Duration.ofMillis(500))));
    }

    public static void raw(CommandSender to, String text) {
        to.sendMessage(tr(to, text));
    }

    private static void line(CommandSender to, String colour, String text) {
        Wording w = wording;
        to.sendMessage(w == null ? PREFIX + colour + text : w.prefix() + colour + w.say(to, text));
    }
}
