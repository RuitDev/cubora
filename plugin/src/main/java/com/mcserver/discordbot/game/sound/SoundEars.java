package com.mcserver.discordbot.game.sound;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hears which sounds the server sends to a player. Paper has no event for that, so it looks at what goes out on the
 * player's connection. Everything is found by its type and not by its name: the names inside the server differ between
 * versions. Nothing is changed or held back.
 */
final class SoundEars {

    private static final String NAME = "cubora-ears";
    /** The two messages that carry a sound, by their names before and since Minecraft 1.20.5. */
    private static final Set<String> SOUNDS = Set.of("ClientboundSoundPacket", "ClientboundSoundEntityPacket", "PacketPlayOutNamedSoundEffect", "PacketPlayOutEntitySound");
    private static final Pattern EVENT = Pattern.compile("minecraft:sound_event / minecraft:([a-z0-9_./-]+)");

    private final Predicate<String> wanted;
    private final BiConsumer<UUID, String> heard;
    private volatile boolean told;

    /**
     * @param wanted whether somebody waits for this sound. Any thread, and asked often.
     * @param heard  a wanted sound went out to this player. Any thread.
     */
    SoundEars(Predicate<String> wanted, BiConsumer<UUID, String> heard) {
        this.wanted = wanted;
        this.heard = heard;
    }

    void on(Player p) {
        UUID id = p.getUniqueId();
        try {
            Channel channel = channel(p);
            channel.eventLoop().execute(() -> {
                if (channel.pipeline().get(NAME) == null && channel.pipeline().get("packet_handler") != null) {
                    channel.pipeline().addBefore("packet_handler", NAME, new Listener(id));
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (told) return;
            told = true;
            Logger.getLogger("Cubora").warning("This version of the server does not let Cubora hear its sounds, so the sound challenge only notices some of them: " + e);
        }
    }

    void off(Player p) {
        try {
            Channel channel = channel(p);
            channel.eventLoop().execute(() -> {
                if (channel.pipeline().get(NAME) != null) channel.pipeline().remove(NAME);
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Said when it was put there.
        }
    }

    /** The name of the sound in such a message, or null. */
    static String event(Object packet) {
        if (!SOUNDS.contains(packet.getClass().getSimpleName())) return null;
        for (Field field : packet.getClass().getDeclaredFields()) {
            if (field.getType().isPrimitive() || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            try {
                field.setAccessible(true);
                Matcher found = EVENT.matcher(String.valueOf(field.get(packet)));
                if (found.find()) return found.group(1);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    private static Channel channel(Player p) throws ReflectiveOperationException {
        Method handle = p.getClass().getMethod("getHandle");
        Object listener = find(handle.invoke(p), "ServerGamePacketListenerImpl", "PlayerConnection");
        Object connection = find(listener, "Connection", "NetworkManager");
        return (Channel) find(connection, "Channel");
    }

    private static Object find(Object in, String... types) throws ReflectiveOperationException {
        if (in == null) throw new NoSuchFieldException(types[0]);
        for (Class<?> c = in.getClass(); c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!Set.of(types).contains(field.getType().getSimpleName())) continue;
                field.setAccessible(true);
                Object value = field.get(in);
                if (value != null) return value;
            }
        }
        throw new NoSuchFieldException(types[0]);
    }

    private final class Listener extends ChannelDuplexHandler {
        private final UUID player;

        Listener(UUID player) {
            this.player = player;
        }

        @Override
        public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
            String event = event(message);
            if (event != null && wanted.test(event)) heard.accept(player, event);
            super.write(ctx, message, promise);
        }
    }
}
