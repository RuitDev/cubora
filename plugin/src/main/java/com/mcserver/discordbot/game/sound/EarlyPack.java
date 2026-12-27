package com.mcserver.discordbot.game.sound;

import com.destroystokyo.paper.profile.PlayerProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Hands out the sound pack before a player is in the world. The game stands still while it loads a pack, and that
 * is only noticed in the world. Needs a recent Paper; older versions get the pack after joining.
 */
final class EarlyPack implements Listener {

    /** @param address where this player's game finds the pack */
    record Offer(UUID id, String address, byte[] sha1, String prompt, boolean required) { }

    /** Time to say yes and to download. After it the player comes in, and the pack follows when it is there. */
    private static final int WAIT_SECONDS = 45;
    private static final int MOST = 500;

    private final Function<InetSocketAddress, Offer> offers;
    private final Consumer<String> failed;
    /** Who was offered which pack at the door, by its checksum. */
    private final Map<UUID, String> given = new ConcurrentHashMap<>();

    /**
     * @param offers what to offer someone who joins through this address, or null for nothing. Any thread.
     * @param failed hears the name of a player whose game could not download it. Any thread.
     */
    EarlyPack(Function<InetSocketAddress, Offer> offers, Consumer<String> failed) {
        this.offers = offers;
        this.failed = failed;
    }

    void start(Plugin plugin) {
        try {
            Class<? extends Event> found = Class.forName("io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent").asSubclass(Event.class);
            Method connection = found.getMethod("getConnection");
            Class<?> line = connection.getReturnType();
            Method profile = line.getMethod("getProfile");
            Method host = line.getMethod("getVirtualHost");
            Method audience = line.getMethod("getAudience");
            Sender sender = new Sender();
            Bukkit.getPluginManager().registerEvent(found, this, EventPriority.NORMAL, (self, event) -> {
                try {
                    Object from = connection.invoke(event);
                    offer((PlayerProfile) profile.invoke(from), (InetSocketAddress) host.invoke(from), audience.invoke(from), sender);
                } catch (ReflectiveOperationException e) {
                    plugin.getLogger().warning("The server's sounds could not be sent before joining: " + e);
                }
            }, plugin);
        } catch (ReflectiveOperationException e) {
            // An older version: everyone gets it after joining.
        }
    }

    void stop() {
        HandlerList.unregisterAll(this);
        given.clear();
    }

    /** Whether the player was offered this pack before they came in. Answers once. */
    boolean had(UUID player, byte[] sha1) {
        String hash = given.remove(player);
        return hash != null && hash.equals(HexFormat.of().formatHex(sha1));
    }

    private void offer(PlayerProfile who, InetSocketAddress host, Object audience, Sender sender) throws ReflectiveOperationException {
        Offer offer = who.getId() == null ? null : offers.apply(host);
        if (offer == null) return;
        String hash = HexFormat.of().formatHex(offer.sha1());
        CompletableFuture<String> done = new CompletableFuture<>();
        if (given.size() >= MOST) given.clear();
        given.put(who.getId(), hash);
        sender.send(audience, offer, hash, done);
        try {
            if (done.get(WAIT_SECONDS, TimeUnit.SECONDS).equals("FAILED_DOWNLOAD")) failed.accept(who.getName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // They have waited long enough.
        }
    }

    /** The part of Adventure for resource packs, which is newer than the API this is built with. */
    private static final class Sender {
        private final Class<?> callback = Class.forName("net.kyori.adventure.resource.ResourcePackCallback");
        private final Class<?> info = Class.forName("net.kyori.adventure.resource.ResourcePackInfo");
        private final Class<?> like = Class.forName("net.kyori.adventure.resource.ResourcePackInfoLike");
        private final Class<?> request = Class.forName("net.kyori.adventure.resource.ResourcePackRequest");
        private final Class<?> builder = Class.forName("net.kyori.adventure.resource.ResourcePackRequest$Builder");
        private final Method intermediate = Class.forName("net.kyori.adventure.resource.ResourcePackStatus").getMethod("intermediate");
        private final Method send = Class.forName("net.kyori.adventure.audience.Audience").getMethod("sendResourcePacks", request);

        Sender() throws ReflectiveOperationException { }

        void send(Object audience, Offer offer, String hash, CompletableFuture<String> done) throws ReflectiveOperationException {
            Object pack = info.getMethod("resourcePackInfo", UUID.class, URI.class, String.class).invoke(null, offer.id(), URI.create(offer.address()), hash);
            Object answer = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[] {callback}, (self, method, arguments) -> switch (method.getName()) {
                case "packEventReceived" -> {
                    if (!(boolean) intermediate.invoke(arguments[1])) done.complete(arguments[1].toString());
                    yield null;
                }
                case "equals" -> self == arguments[0];
                case "hashCode" -> System.identityHashCode(self);
                default -> "Cubora sounds";
            });
            Object packs = java.lang.reflect.Array.newInstance(like, 0);
            Object made = request.getMethod("resourcePackRequest").invoke(null);
            builder.getMethod("packs", like, packs.getClass()).invoke(made, pack, packs);
            builder.getMethod("callback", callback).invoke(made, answer);
            builder.getMethod("required", boolean.class).invoke(made, offer.required());
            builder.getMethod("prompt", Component.class).invoke(made, Component.text(offer.prompt()));
            send.invoke(audience, builder.getMethod("build").invoke(made));
        }
    }
}
