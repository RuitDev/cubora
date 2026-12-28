package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.util.EnumSet;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Shows people on Discord what to type into Minecraft: in the how-to-join message, as the name of a locked voice channel
 * at the top, and as a message when it changes.
 */
final class ServerAddress {

    /** A name or number, with a port if there is one. */
    private static final Pattern FORM = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9.-]{0,88}[A-Za-z0-9])?(?::\\d{1,5})?|\\[[0-9A-Fa-f:]{2,45}](?::\\d{1,5})?");

    private ServerAddress() { }

    /** Why this can't be an address, or null. Blank is fine: it takes the address away. */
    static String problem(String text) {
        return text.isEmpty() || FORM.matcher(text).matches() ? null : "An address looks like play.example.com or 203.0.113.5:25565, without spaces.";
    }

    /** {@code host:port} as the two things a Bedrock player types. */
    static String bedrockWords(String address) {
        String[] parts = split(address);
        return "address `" + parts[0] + "`" + (parts[1].isEmpty() ? "" : ", port `" + parts[1] + "`");
    }

    /** The host and the port, which is blank when there is none. */
    static String[] split(String address) {
        String clean = address.replace("`", "");
        int colon = clean.lastIndexOf(':');
        // The colons inside [2001:db8::1] belong to the host.
        return colon < 0 || clean.endsWith("]") ? new String[] {clean, ""} : new String[] {clean.substring(0, colon), clean.substring(colon + 1)};
    }

    /** Tells everyone. @param ids what /setup made there. @param first there was none before */
    static void announce(Guild guild, SetupService service, Map<String, String> ids, String address, boolean first) {
        // The first address just fills in the message about joining, where there is one.
        if (first && !service.setting(guild.getId(), SetupContent.JOIN_MESSAGE).isEmpty()) return;
        String chat = service.chatChannel(guild);
        TextChannel channel = text(guild, chat != null ? chat : ids.get(Blueprint.CHAT));
        if (channel == null) channel = text(guild, ids.get("announcements"));
        if (channel == null) return;
        channel.sendMessageEmbeds(EmbedUtil.base().setTimestamp(null).setTitle(first ? "📍 You can join now" : "📍 The server address has changed")
                .setDescription("```\n" + address + "\n```" + (service.bedrock(guild.getId()).isEmpty() ? "" : "**Bedrock:** " + bedrockWords(service.bedrock(guild.getId())) + "\n") + (first ? "In Minecraft: **Multiplayer**, **Add Server**, then paste it into **Server Address**."
                        : "The old one does not work any more. In Minecraft choose the server, press **Edit** and paste this one.")).build()).queue(ok -> { }, err -> { });
    }

    private static TextChannel text(Guild guild, String id) {
        TextChannel channel = id == null ? null : guild.getTextChannelById(id);
        return channel != null && channel.canTalk() ? channel : null;
    }

    /**
     * The locked channels at the very top: where Java players join, and under it where phones and consoles do, on a
     * server that lets them in. One an admin deleted is not made again.
     */
    static void show(Guild guild, SetupService service, String address) {
        String id = guild.getId();
        if (address.isEmpty() && !service.isConfigured(id) && service.infoChannel(id, SetupService.ADDRESS_CHANNEL).isBlank()) return;
        locked(guild, service, SetupService.ADDRESS_CHANNEL, address.isEmpty() ? "📍 IP: not set yet" : "📍 IP: " + address, 0);
        String bedrock = service.bedrock(id);
        if (!bedrock.isEmpty() || service.phones() || !service.infoChannel(id, SetupService.BEDROCK_CHANNEL).isBlank()) {
            locked(guild, service, SetupService.BEDROCK_CHANNEL, "📱 Bedrock: " + (!bedrock.isEmpty() ? bedrock : service.phones() ? "not set yet" : "off"), 1);
        }
    }

    /**
     * Makes or renames one of the locked voice channels at the top: everyone sees it, nobody can join. Returns false when
     * there is nothing to change or the bot may not. One at a time: two calls at once would each make a channel.
     */
    static synchronized boolean locked(Guild guild, SetupService service, String key, String wanted, int position) {
        String name = wanted.length() > 100 ? wanted.substring(0, 100) : wanted;
        String id = service.infoChannel(guild.getId(), key);
        if (!id.isBlank()) {
            VoiceChannel channel = guild.getVoiceChannelById(id);
            if (channel == null || channel.getName().equals(name) || !guild.getSelfMember().hasPermission(channel, Permission.MANAGE_CHANNEL)) return false;
            channel.getManager().setName(name).queue(ok -> { }, err -> { });
            return true;
        }
        if (!guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES, Permission.VOICE_CONNECT)) return false;
        VoiceChannel made = guild.createVoiceChannel(name).setPosition(position)
                .addPermissionOverride(guild.getSelfMember(), EnumSet.of(Permission.VOICE_CONNECT, Permission.MANAGE_CHANNEL), EnumSet.noneOf(Permission.class))
                .addPermissionOverride(guild.getPublicRole(), EnumSet.of(Permission.VIEW_CHANNEL), EnumSet.of(Permission.VOICE_CONNECT))
                .complete();
        service.storeInfoChannel(guild.getId(), key, made.getId());
        return true;
    }
}
