package com.mcserver.discordbot.setup;

import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.function.Consumer;

/**
 * What happens when the bot meets a server that has never been set up: it asks there whether it should build the whole
 * Discord server. Nothing is made before an Administrator says yes. It asks once per server (remembered in the
 * database); where it can write nowhere, the owner gets a DM pointing at {@code /setup}.
 *
 * Servers the bot was already in that have settings stored (configured by hand before /setup existed)
 * are left alone.
 */
public class FirstRunListener extends ListenerAdapter {

    private final SettingsStore settings;
    private final SetupService setup;
    private final Consumer<String> warn;
    private final SetupRunner runner;
    private final boolean ask;

    /** @param ask whether to ask in a new server ({@code setup.first-run-dm}); taking over happens either way */
    public FirstRunListener(SettingsStore settings, SetupRunner runner, boolean ask, Consumer<String> warn) {
        this.runner = runner;
        this.ask = ask;
        this.settings = settings;
        this.setup = runner.service();
        this.warn = warn;
    }

    @Override
    public void onGuildJoin(GuildJoinEvent event) {
        maybeAsk(event.getGuild(), true);
    }

    @Override
    public void onGuildReady(GuildReadyEvent event) {
        // The version and the address in the how-to-join message may have changed while the server was off.
        if (setup.isConfigured(event.getGuild().getId())) runner.refresh(event.getGuild());
        else maybeAsk(event.getGuild(), false);
    }

    private void maybeAsk(Guild guild, boolean justJoined) {
        try {
            String id = guild.getId();
            // Built by Cubora before, for a server whose data is not here: take it over, never offer to build it again.
            if (!setup.isConfigured(id) && runner.adopt(guild)) return;
            if (!ask || setup.isConfigured(id) || settings.get(id, SetupService.DM_SENT_KEY) != null) return;
            if (!justJoined && settings.hasAny(id)) return; // set up by hand earlier: don't nag
            settings.set(id, SetupService.DM_SENT_KEY, "asked");

            TextChannel channel = guild.getSystemChannel();
            if (channel == null || !channel.canTalk()) channel = guild.getTextChannels().stream().filter(TextChannel::canTalk).findFirst().orElse(null);
            if (channel == null) {
                writeToOwner(guild);
                return;
            }
            MessageEmbed embed = EmbedUtil.base().setTimestamp(null)
                    .setTitle("👋 Hi! Shall I set up this Discord server?")
                    .setDescription("Press the button and I make everything: a chat shared with Minecraft, voice rooms, support and ranks."
                            + (ServerBuilder.snapshot(guild).untouched() ? "" : "\n\nThe channels that are here now make room for the new ones. I show you which, and ask once more before I delete them."))
                    .build();
            channel.sendMessage("<@" + guild.getOwnerId() + ">").addEmbeds(embed).setComponents(ActionRow.of(
                    Button.success(SetupScreens.YES, "Build my server").withEmoji(Emoji.fromUnicode("✨")),
                    Button.primary(SetupScreens.OPEN, "Let me choose first"),
                    Button.secondary(SetupScreens.NO, "No, thanks"))).queue(sent -> setup.storeQuestion(id, sent.getChannelId(), sent.getId()), err -> writeToOwner(guild));
        } catch (RuntimeException e) {
            warn.accept("Could not ask about the setup in " + guild.getName() + ": " + e.getMessage());
        }
    }

    private static void writeToOwner(Guild guild) {
        MessageEmbed embed = EmbedUtil.base()
                .setTitle("👋 Thanks for adding Cubora to " + guild.getName())
                .setDescription("Type **/setup** there and I build the whole server for you.\n\n"
                        + "I can't write in any channel yet. The easiest way is to give my role **Administrator**, which the invite link asks for.")
                .build();
        guild.retrieveOwner().queue(owner -> owner.getUser().openPrivateChannel().queue(
                dm -> dm.sendMessageEmbeds(embed).queue(ok -> { }, err -> { }), err -> { }), err -> { });
    }
}
