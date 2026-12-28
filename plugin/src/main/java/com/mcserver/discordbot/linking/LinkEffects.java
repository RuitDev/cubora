package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.util.EmbedUtil;
import com.mcserver.discordbot.util.SettingsStore;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.FileUpload;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Everything that follows a successful link or unlink, whichever side it was started from:
 * the nickname, the Linked role and the "you are linked" message with a skin render.
 */
public class LinkEffects {

    private final Supplier<JDA> jda;
    private final LinkStore linkStore;
    private final LinkedRoleService linkedRole;
    private final boolean skinRender;
    private final NicknameSync names;
    private final SettingsStore settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();

    /** Per Discord server: whether players get their head as a picture when they link. On unless it says false. */
    public static final String PICTURE = "linked.picture";
    private volatile java.util.function.Consumer<String> onChange = discordId -> { };

    /** Called with the Discord id after every link and unlink, on whichever thread did it (rank sync listens). */
    public void onChange(java.util.function.Consumer<String> listener) {
        this.onChange = listener;
    }

    public LinkEffects(Supplier<JDA> jda, LinkStore linkStore, LinkedRoleService linkedRole, NicknameSync names,
                       SettingsStore settings, boolean skinRender) {
        this.jda = jda;
        this.linkStore = linkStore;
        this.linkedRole = linkedRole;
        this.skinRender = skinRender;
        this.names = names;
        this.settings = settings;
    }

    /** The short "Account linked" embed, with the player's head when {@code linked.skin-render} is on. */
    public MessageEmbed linkedEmbed(UUID uuid, String minecraftName) {
        EmbedBuilder embed = EmbedUtil.base()
                .setTitle("✅ Account linked")
                .setDescription("**" + minecraftName + "**");
        if (skinRender) embed.setThumbnail(SkinRender.avatar(uuid, minecraftName, 64));
        return embed.build();
    }

    /** Nickname + Linked role in every shared server. No message is sent. */
    public void applyLink(String discordId, String minecraftName) {
        for (String old : linkStore.drainDisplaced()) {
            if (old.equals(discordId)) continue;
            linkedRole.revoke(old);
            dm(old, "Your link to a Minecraft account was replaced: someone with access to that Minecraft account linked it to"
                    + " another Discord account. If that wasn't you, change your Minecraft password and tell the server's staff.");
            onChange.accept(old);
        }
        names.syncAll(discordId, minecraftName);
        linkedRole.grant(discordId);
        onChange.accept(discordId);
    }

    /** {@link #applyLink} plus a DM with the head - for links finished in Minecraft, where Discord has no channel to answer in. */
    public void notifyLinked(String discordId, UUID uuid, String minecraftName) {
        applyLink(discordId, minecraftName);
        JDA api = jda.get();
        if (api == null) return;
        MessageEmbed embed = linkedEmbed(uuid, minecraftName);
        api.retrieveUserById(discordId).queue(
                user -> user.openPrivateChannel().queue(
                        dm -> dm.sendMessageEmbeds(embed).queue(ok -> sendPicture(discordId, uuid, minecraftName), errSend -> { }),
                        errOpen -> { }),
                errUser -> { });
    }

    /**
     * Sends the player their own head, ready to be used as a profile picture: Discord lets nobody but the person change
     * that. Nothing is sent when the skin can not be found.
     */
    public void sendPicture(String discordId, UUID uuid, String minecraftName) {
        JDA api = jda.get();
        if (api == null || api.getGuilds().stream().noneMatch(guild -> !"false".equalsIgnoreCase(settings.get(guild.getId(), PICTURE, "true")))) return;
        CompletableFuture<byte[]> picture = skin(SkinRender.texture(uuid))
                .handle((bytes, error) -> error == null ? CompletableFuture.completedFuture(bytes) : skin(SkinRender.skin(uuid, minecraftName)))
                .thenCompose(found -> found);
        picture.whenComplete((png, error) -> {
            if (error != null) return;
            EmbedBuilder embed = EmbedUtil.base().setTimestamp(null).setTitle("🖼️ Your Minecraft head")
                    .setDescription("Like it? Save the picture, then on Discord open **User Settings**, **Profiles**, **Change Avatar** and choose it."
                            + (names.ownsOne(discordId) ? "\n\nDiscord lets no bot rename the owner of a server, so set your name there yourself: **" + minecraftName + "**." : ""))
                    .setImage("attachment://head.png");
            api.retrieveUserById(discordId).queue(user -> user.openPrivateChannel().queue(
                    dm -> dm.sendMessageEmbeds(embed.build()).addFiles(FileUpload.fromData(png, "head.png")).queue(ok -> { }, errSend -> { }),
                    errOpen -> { }), errUser -> { });
        });
    }

    /** Downloads a skin and draws the head. */
    private CompletableFuture<byte[]> skin(String url) {
        if (url == null) return CompletableFuture.failedFuture(new IOException("unknown skin"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).header("User-Agent", "Cubora").build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(answer -> {
            try {
                BufferedImage image = answer.statusCode() == 200 ? ImageIO.read(new ByteArrayInputStream(answer.body())) : null;
                if (image == null) throw new IOException("no picture at " + url);
                return HeadPicture.png(image);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /** Removes the Linked role after an unlink. */
    public void applyUnlink(String discordId) {
        linkedRole.revoke(discordId);
        onChange.accept(discordId);
    }

    /** Best effort: people can have DMs closed. */
    public void dm(String discordId, String text) {
        JDA api = jda.get();
        if (api == null) return;
        api.retrieveUserById(discordId).queue(
                user -> user.openPrivateChannel().queue(dm -> dm.sendMessage(text).queue(ok -> { }, errSend -> { }), errOpen -> { }),
                errUser -> { });
    }
}
