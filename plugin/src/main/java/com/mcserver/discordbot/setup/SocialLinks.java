package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;

import java.util.EnumSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The message in the #cubora channel of a built Discord server: where to find Cubora. The build makes the channel; a
 * deleted channel or message is put back at the next look, once a minute.
 */
public final class SocialLinks {

    static final String CHANNEL_KEY = "setup.links-channel-id";
    static final String MESSAGE_KEY = "setup.links-message-id";
    static final String NAME = "cubora";

    private final Supplier<JDA> jda;
    private final SetupService service;
    private final Predicate<String> building;
    private final Consumer<String> warn;

    public SocialLinks(Supplier<JDA> jda, SetupService service, Predicate<String> building, Consumer<String> warn) {
        this.jda = jda;
        this.service = service;
        this.building = building;
        this.warn = warn;
    }

    static MessageEmbed embed() {
        return EmbedUtil.base().setTimestamp(null).setTitle("Made with Cubora", "https://github.com/botikaolife/cubora")
                .setDescription("""
                        This server runs on Cubora, free and open source.

                        ▶️ [YouTube](https://www.youtube.com/@getcubora)
                        🎵 [TikTok](https://www.tiktok.com/@getcubora)
                        📸 [Instagram](https://www.instagram.com/getcubora/)
                        💬 [Discord](https://discord.gg/YEbB3juR5r)
                        💻 [GitHub](https://github.com/botikaolife/cubora)""")
                .build();
    }

    /** Timer thread. */
    public void tick() {
        JDA bot = jda.get();
        if (bot == null || bot.getStatus() != JDA.Status.CONNECTED) return;
        for (Guild guild : bot.getGuilds()) {
            // Only where the server was built: a channel made before that would get in the way of the build.
            if (!service.isConfigured(guild.getId()) || building.test(guild.getId())) continue;
            try {
                keep(guild);
            } catch (RuntimeException e) {
                warn.accept("Could not keep #" + NAME + " in " + guild.getName() + ": " + e.getMessage());
            }
        }
    }

    private void keep(Guild guild) {
        String id = service.infoChannel(guild.getId(), CHANNEL_KEY);
        TextChannel channel = id.isBlank() ? null : guild.getTextChannelById(id);
        if (channel == null) {
            if (!guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES)) return;
            MadeItems.Made info = service.made(guild.getId()).items().get(Blueprint.INFO);
            Category home = info == null ? null : guild.getCategoryById(info.id());
            channel = guild.createTextChannel(NAME, home)
                    .addPermissionOverride(guild.getSelfMember(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS), EnumSet.noneOf(Permission.class))
                    .addPermissionOverride(guild.getPublicRole(), EnumSet.of(Permission.VIEW_CHANNEL), EnumSet.of(Permission.MESSAGE_SEND))
                    .complete();
            service.storeInfoChannel(guild.getId(), CHANNEL_KEY, channel.getId());
            service.setSetting(guild.getId(), MESSAGE_KEY, "");
        }
        if (!channel.canTalk()) return;
        String message = service.setting(guild.getId(), MESSAGE_KEY);
        if (!message.isBlank()) {
            try {
                channel.retrieveMessageById(message).complete();
                return;
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) return; // again at the next look
            }
        }
        service.setSetting(guild.getId(), MESSAGE_KEY, channel.sendMessageEmbeds(embed()).complete().getId());
    }
}
