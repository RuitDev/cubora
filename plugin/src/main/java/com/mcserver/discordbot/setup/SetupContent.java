package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.guild.tickets.TicketDesk;
import com.mcserver.discordbot.support.RulesService;
import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

import java.awt.Color;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The first message in the channels {@code /setup} made, so a new server does not look empty. Only channels that did
 * not exist before get one, so running the setup again never posts twice. The launcher can post one of them again.
 */
final class SetupContent {

    static final List<String> FIRST_RULES = List.of(
            "Be kind. No insults, hate or harassment.",
            "No cheats, hacked clients or exploits.",
            "Don't break or steal what others built.",
            "No spam and no advertising.",
            "Keep private things private, yours and everyone else's.",
            "Something wrong? Tell the staff instead of fighting.");

    /** The parts that have a message. */
    static final List<String> PARTS = List.of("welcome", "rules", "how-to-join", "tutorial", Blueprint.SUGGESTIONS, "help", "tickets", "staff-chat");

    /** The message with the server address had a channel of its own in older builds. Now it is the welcome message. */
    static final String JOIN = "how-to-join";
    private static final String JOIN_TITLE = "👋 Welcome to ";
    static final String FEEDBACK_URL = "https://github.com/RuitDev/cubora/issues/new/choose";

    /** Whether a message with this title is the welcome message, or what an older version wrote in its place. */
    static boolean isJoinTitle(String title) {
        return title != null && (title.startsWith(JOIN_TITLE) || title.equals("📍 Server address") || title.equals("How to join"));
    }

    /** Where the welcome message is, as {@code channel/message}: it changes with the server address. */
    static final String JOIN_MESSAGE = "setup.join-message";

    /** @param version the Minecraft version people need. @param website where Cubora can be downloaded */
    record Facts(String version, String website) { }

    private final SettingsStore settings;
    private final RulesService rules;
    private final Predicate<String> ticketDesk;
    private final Facts facts;
    private final BooleanSupplier phones;

    /** @param ticketDesk whether the ticket buttons work on this Discord server. @param phones whether phones and consoles can join */
    SetupContent(SettingsStore settings, RulesService rules, Predicate<String> ticketDesk, Facts facts, BooleanSupplier phones) {
        this.settings = settings;
        this.rules = rules;
        this.ticketDesk = ticketDesk;
        this.facts = facts;
        this.phones = phones;
    }

    /** @param color the theme's colour, or null for the usual one */
    void post(Guild guild, ServerBuilder.Result built, Integer color) {
        for (String key : PARTS) {
            if (isJoin(key)) continue;
            String id = built.ids().get(key);
            TextChannel channel = id == null ? null : guild.getTextChannelById(id);
            if (channel == null || !channel.canTalk()) continue;
            if (built.fresh().contains(key)) sendNow(guild, key, channel, built.ids(), color);
            else if (key.equals("tickets")) sendButtonsIfMissing(guild, channel, built.ids(), color);
        }
    }

    /**
     * Shows the one welcome message: in the welcome channel, or in the chat of a server without one. It is edited when
     * the address changes, and posted only when there is none yet or its channel is new.
     */
    void showJoin(Guild guild, ServerBuilder.Result built, String chatId, Integer color) {
        Map<String, String> ids = built.ids();
        String[] place = settings.get(guild.getId(), JOIN_MESSAGE, "").split("/");
        if (place.length == 2 && guild.getTextChannelById(place[0]) != null) {
            if (!built.fresh().contains(Blueprint.WELCOME)) {
                refreshJoin(guild, ids, color);
                return;
            }
            guild.getTextChannelById(place[0]).deleteMessageById(place[1]).queue(ok -> { }, error -> { });
        }
        String id = ids.getOrDefault(Blueprint.WELCOME, ids.getOrDefault(JOIN, chatId));
        TextChannel channel = id == null ? null : guild.getTextChannelById(id);
        if (channel != null && channel.canTalk()) sendNow(guild, JOIN, channel, ids, color);
    }

    private static boolean isJoin(String key) {
        return key.equals(JOIN) || key.equals(Blueprint.WELCOME);
    }

    /** A ticket channel that was there before may have no buttons of the bot, and then nobody can open a ticket. */
    private void sendButtonsIfMissing(Guild guild, TextChannel channel, Map<String, String> ids, Integer color) {
        if (!ticketDesk.test(guild.getId())) return;
        channel.getHistory().retrievePast(30).queue(messages -> {
            boolean there = messages.stream().anyMatch(m -> m.getAuthor().getId().equals(guild.getSelfMember().getId()) && !m.getComponents().isEmpty());
            if (!there) send(guild, "tickets", channel, ids, color, error -> { });
        }, error -> { });
    }

    /** During a build: waits until it is there, so that the messages of a channel keep their order. A refused one is left out. */
    private void sendNow(Guild guild, String key, TextChannel channel, Map<String, String> ids, Integer color) {
        try {
            Message sent = channel.sendMessage(message(guild, key, ids, color)).complete();
            if (isJoin(key)) settings.set(guild.getId(), JOIN_MESSAGE, channel.getId() + "/" + sent.getId());
        } catch (RuntimeException e) {
            // The channel works without its first message, and the launcher can post it again.
        }
    }

    /** Posts one of the {@link #PARTS} into this channel. @param failed gets the reason */
    void send(Guild guild, String key, TextChannel channel, Map<String, String> ids, Integer color, Consumer<String> failed) {
        channel.sendMessage(message(guild, key, ids, color)).queue(sent -> {
            if (isJoin(key)) settings.set(guild.getId(), JOIN_MESSAGE, channel.getId() + "/" + sent.getId());
        }, error -> failed.accept(error.getMessage()));
    }

    /** Writes the present address into the welcome message, if the bot posted one and it is still there. */
    void refreshJoin(Guild guild, Map<String, String> ids, Integer color) {
        String[] place = settings.get(guild.getId(), JOIN_MESSAGE, "").split("/");
        TextChannel channel = place.length == 2 ? guild.getTextChannelById(place[0]) : null;
        if (channel == null || !channel.canTalk()) return;
        channel.editMessageById(place[1], MessageEditData.fromCreateData(message(guild, JOIN, ids, color))).queue(ok -> { }, err -> { });
    }

    private MessageCreateData message(Guild guild, String key, Map<String, String> known, Integer color) {
        Map<String, String> ids = new HashMap<>(known);
        ids.values().removeIf(id -> guild.getGuildChannelById(id) == null);
        MessageCreateBuilder out = new MessageCreateBuilder();
        EmbedBuilder embed = switch (key) {
            case "rules" -> embed("Rules", rulesText(guild.getId()));
            case Blueprint.WELCOME, JOIN -> embed(JOIN_TITLE + guild.getName(), welcome(ids, settings.get(guild.getId(), SetupService.ADDRESS_KEY, ""),
                    settings.get(guild.getId(), SetupService.BEDROCK_KEY, ""), phones.getAsBoolean(), facts.version()));
            case "tutorial" -> {
                if (facts.website() != null) out.setComponents(ActionRow.of(Button.link(facts.website(), "Get Cubora")));
                yield embed("How this place works", tutorial(ids, guild.getName()));
            }
            case "tickets" -> {
                if (!ticketDesk.test(guild.getId())) yield embed("Need help in private?", "Type `/ticket` and choose **open**. Only you and the staff will see it.");
                var row = TicketDesk.buttons(settings.get(guild.getId(), TicketDesk.TOPICS, ""));
                out.setComponents(row);
                yield embed("🎫 Need help?", "Press the button that fits. A private chat opens that only you and the staff can see.");
            }
            case "help" -> embed("❓ Questions", "Ask your question here, and somebody will answer."
                    + (ids.containsKey("tickets") ? "\n\nSomething private, or a report about a player? Open a ticket in <#" + ids.get("tickets") + ">." : ""));
            case Blueprint.SUGGESTIONS -> embed("💡 Your ideas", "Write your idea here as a normal message, with a picture if you like. I turn it into a vote: ✅ for yes, ❌ for no.");
            case "staff-chat" -> embed("🗝️ Staff only", "Only the staff can see this channel.\n\n"
                    + "**Tickets** appear as new channels. Press **Claim** to take one and **Close** when it is done.\n"
                    + "**On Discord** `/warn`, `/timeout`, `/kick` and `/ban` work on members.\n"
                    + "**Settings** of the bot are under `/settings`, or in the Cubora launcher."
                    + (ids.containsKey("mod-logs") ? "\n\nWhat was done is written in <#" + ids.get("mod-logs") + ">." : ""));
            default -> throw new IllegalArgumentException("There is no message called " + key + ".");
        };
        if (color != null) embed.setColor(new Color(color));
        return out.setEmbeds(embed.build()).build();
    }

    private static EmbedBuilder embed(String title, String text) {
        return EmbedUtil.base().setTimestamp(null).setTitle(title.length() > 200 ? title.substring(0, 200) : title).setDescription(text);
    }

    /** What somebody who just came in wants to know, the way a person would say it. */
    static String welcome(Map<String, String> ids, String address, String bedrock, boolean phones, String version) {
        StringBuilder out = new StringBuilder("This is the Discord of our Minecraft server. Good to have you here!\n\n**☕ Java Edition** (PC, Mac, Linux)\n");
        if (address.isBlank()) out.append("The IP will be here as soon as the server has one.\n");
        else {
            String[] java = ServerAddress.split(address);
            out.append("```\n").append(address.replace("`", "")).append("\n```\nAddress: `").append(java[0]).append("`\nPort: ")
                    .append(java[1].isEmpty() ? "none, leave it out" : "`" + java[1] + "`")
                    .append(version == null || version.isBlank() ? "" : "\nVersion: " + version)
                    .append("\nPress **Multiplayer**, then **Add Server**, and paste the line above.\n");
        }
        if (!bedrock.isBlank()) {
            String[] phone = ServerAddress.split(bedrock);
            out.append("\n**📱 Bedrock Edition** (phone, tablet, console, Windows)\nAddress: `").append(phone[0]).append("`\nPort: `")
                    .append(phone[1].isEmpty() ? "19132" : phone[1]).append("`\nPress **Play**, then **Servers**, then **Add Server**, and type both in.\n");
        } else if (phones) out.append("\n**📱 Bedrock Edition** (phone, tablet, console, Windows)\nThe address and port will be here soon.\n");
        out.append("\n**What now?**");
        if (ids.containsKey("rules")) out.append("\nHave a quick look at <#").append(ids.get("rules")).append(">.");
        if (ids.containsKey(Blueprint.CHAT)) out.append("\nSay hi in <#").append(ids.get(Blueprint.CHAT)).append(">.");
        if (ids.containsKey("help")) out.append("\nStuck? Ask in <#").append(ids.get("help")).append(">.");
        if (ids.containsKey("tickets")) out.append("\nSomething private? Open a ticket in <#").append(ids.get("tickets")).append(">.");
        return out.append("\nType `/link` to connect your Minecraft account.").toString();
    }

    private static void line(StringBuilder out, Map<String, String> ids, String key, String emoji, String text) {
        if (ids.containsKey(key)) out.append('\n').append(emoji).append(" <#").append(ids.get(key)).append("> ").append(text);
    }

    static String tutorial(Map<String, String> ids, String name) {
        StringBuilder out = new StringBuilder("**").append(name).append("** is a Minecraft server and this Discord, connected by one bot.\n");
        line(out, ids, Blueprint.WELCOME, "👋", "how to get into the game");
        line(out, ids, Blueprint.CHAT, "💬", "what you write here is read in the game, and the other way round");
        line(out, ids, Blueprint.FIRST_VOICE, "🔊", "talk while you play");
        line(out, ids, "tickets", "🎫", "a problem? Open a ticket");
        return out.append("\n\n**Good commands**\n`/link` connects your Minecraft account\n`/players` shows who is playing\n`/help` shows everything else")
                .append("\n\n**Want a server like this one?**\nIt runs on Cubora, which is free and open source. It starts a Minecraft server on your own computer in a few clicks, with this bot inside.")
                .toString();
    }

    private String rulesText(String guildId) {
        if (rules.rules(guildId).isEmpty()) rules.set(guildId, String.join(RulesService.SEPARATOR, FIRST_RULES));
        return rules.page(guildId, null).text();
    }
}
