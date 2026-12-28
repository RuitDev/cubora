package com.mcserver.discordbot.guild.suggest;

import com.mcserver.discordbot.support.SupportService;
import com.mcserver.discordbot.util.EmbedUtil;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.utils.FileUpload;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Posts suggestions as the bot's own message with a ✅ and a ❌ to vote with, and a thread to talk about them. They come
 * from {@code /suggest}, and from ordinary messages in the suggestion channel, which are deleted once they are posted.
 */
public final class SuggestionBox {

    private static final Emoji YES = Emoji.fromUnicode("✅");
    private static final Emoji NO = Emoji.fromUnicode("❌");
    /** What a bot may send everywhere. */
    private static final int MAX_PICTURE = 10 * 1024 * 1024;

    private final SupportService support;
    private final SuggestionStore store;
    private final Predicate<String> chat;

    /** @param store numbers the suggestions, may be null. @param chat whether a channel id is the Minecraft chat, which never becomes votes */
    public SuggestionBox(SupportService support, SuggestionStore store, Predicate<String> chat) {
        this.support = support;
        this.store = store;
        this.chat = chat;
    }

    /** Turns a member's message into a suggestion. @return false when it is an ordinary message of another channel */
    public boolean take(MessageReceivedEvent event) {
        String guildId = event.getGuild().getId();
        String channelId = event.getChannel().getId();
        if (!support.settings().suggestionsFromMessages(guildId) || !channelId.equals(support.settings().suggestionChannelId(guildId))
                || chat.test(channelId) || !(event.getChannel() instanceof TextChannel channel)) return false;
        Message message = event.getMessage();
        if (message.getType().isSystem()) return true;
        // Without these the message could not become a vote, or would stand there twice.
        if (!event.getGuild().getSelfMember().hasPermission(channel, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_MANAGE)) return false;
        Message.Attachment picture = message.getAttachments().stream().filter(a -> a.isImage() && a.getSize() <= MAX_PICTURE).findFirst().orElse(null);
        String text = message.getContentRaw().isBlank() && picture != null ? "See the picture." : message.getContentRaw();
        String userId = event.getAuthor().getId();
        SupportService.Verdict verdict = support.suggest(guildId, userId, text, System.currentTimeMillis());
        if (!verdict.ok()) {
            message.delete().queue(ok -> { }, err -> { });
            // The text goes back with the reason, so nobody has to write it again.
            tell(event.getAuthor(), verdict.error() + "\n>>> " + (text.length() > 1500 ? text.substring(0, 1500) : text));
            return true;
        }
        Runnable posted = () -> message.delete().queue(ok -> { }, err -> { });
        Consumer<String> failed = reason -> tell(event.getAuthor(), "Your suggestion could not be posted: " + reason);
        if (picture == null) post(guildId, channel, event.getAuthor(), verdict.text(), null, posted, failed);
        else picture.getProxy().download().whenComplete((in, error) -> {
            // The picture is gone with the member's message, so it is sent again with the bot's.
            FileUpload file = error != null ? null : FileUpload.fromData(in, "suggestion." + (picture.getFileExtension() == null ? "png" : picture.getFileExtension()));
            post(guildId, channel, event.getAuthor(), verdict.text(), file, posted, failed);
        });
        return true;
    }

    /** Posts a text that was checked. @param picture may be null. @param failed gets the reason; the member may try again at once */
    public void post(String guildId, MessageChannel channel, User author, String text, FileUpload picture, Runnable posted, Consumer<String> failed) {
        EmbedBuilder embed = EmbedUtil.base().setTitle("💡 Suggestion").setDescription(text)
                .setAuthor(author.getEffectiveName(), null, author.getEffectiveAvatarUrl())
                .setFooter("Vote with ✅ or ❌");
        if (picture != null) embed.setImage("attachment://" + picture.getName());
        try {
            var action = channel.sendMessageEmbeds(embed.build());
            if (picture != null) action = action.addFiles(picture);
            action.queue(message -> {
                posted.run();
                message.addReaction(YES).queue(ok -> message.addReaction(NO).queue(done -> { }, err -> { }), err -> { });
                long number = store == null ? 0 : store.create(guildId, channel.getId(), message.getId(), author.getId(), text);
                if (number > 0) {
                    message.editMessageEmbeds(embed.setTitle("💡 Suggestion #" + number).build()).queue(ok -> { }, err -> { });
                }
                if (channel instanceof TextChannel place && place.getGuild().getSelfMember().hasPermission(place, Permission.CREATE_PUBLIC_THREADS)) {
                    message.createThreadChannel(threadName(number, text)).queue(ok -> { }, err -> { });
                }
            }, error -> {
                support.suggestionFailed(guildId, author.getId());
                failed.accept(reason(error));
            });
        } catch (RuntimeException e) {
            support.suggestionFailed(guildId, author.getId());
            failed.accept(reason(e));
        }
    }

    static String threadName(long number, String text) {
        String line = text.strip().split("\\R", 2)[0];
        String name = (number > 0 ? "#" + number + " " : "") + line;
        return name.length() <= 60 ? name : name.substring(0, 57) + "...";
    }

    private static String reason(Throwable error) {
        return error instanceof ErrorResponseException e ? e.getMeaning() : error.getMessage();
    }

    /** People can have their direct messages closed; then there is no other place to say it. */
    private static void tell(User user, String text) {
        user.openPrivateChannel().queue(dm -> dm.sendMessage(text).queue(ok -> { }, err -> { }), err -> { });
    }
}
