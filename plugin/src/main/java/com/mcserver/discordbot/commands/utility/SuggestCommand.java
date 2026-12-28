package com.mcserver.discordbot.commands.utility;

import com.mcserver.discordbot.commands.BotCommand;
import com.mcserver.discordbot.guild.suggest.SuggestionBox;
import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.util.ArgsUtil;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import com.mcserver.discordbot.commands.CommandContext;

public class SuggestCommand implements BotCommand {

    private final SupportService support;
    private final SuggestionBox box;

    public SuggestCommand(SupportService support, SuggestionBox box) {
        this.support = support;
        this.box = box;
    }

    @Override public String getName() { return "suggest"; }
    @Override public String getDescription() { return "Post a suggestion for the community to vote on"; }
    @Override public String getUsage() { return "!suggest <your idea>"; }
    @Override public String getExample() { return "!suggest Add a /back command"; }
    @Override public String getCategory() { return "Utility"; }

    @Override
    public void execute(CommandContext event, String[] args) {
        String guildId = event.getGuild().getId();
        String userId = event.getAuthor().getId();
        SupportService.Verdict verdict = support.suggest(guildId, userId, ArgsUtil.joinFrom(args, 0), System.currentTimeMillis());
        if (!verdict.ok()) {
            event.replyPrivate(verdict.error());
            return;
        }

        // The configured suggestion channel, else the channel the command was used in.
        String channelId = support.settings().suggestionChannelId(guildId);
        TextChannel configured = channelId.isEmpty() ? null : event.getGuild().getTextChannelById(channelId);

        event.deleteInvocation();
        box.post(guildId, configured != null ? configured : event.getChannel(), event.getAuthor(), verdict.text(), null, () -> {
            if (configured != null) event.getAuthor().openPrivateChannel().queue(
                    dm -> dm.sendMessage("Your suggestion was posted in " + configured.getAsMention() + ".").queue(ok -> { }, e -> { }),
                    e -> { });
        }, reason -> event.replyPrivate("Couldn't post that suggestion: " + reason));
    }
}
