package com.mcserver.discordbot.guild.voice;

import com.mcserver.discordbot.guild.GuildConfig;
import com.mcserver.discordbot.guild.GuildModules;
import com.mcserver.discordbot.linking.LinkStore;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Discord voice that follows the distance in Minecraft: whoever joins the lobby channel is moved into one room with
 * the players near them, and back when they walk away. Only people who joined the lobby themselves are ever moved. No
 * sound passes through the bot, so there is nothing to install and nothing is recorded. Runs on the timer thread.
 */
public final class NearbyVoice {

    /** Where a player is. */
    public record Place(UUID player, String world, double x, double y, double z) { }

    private static final long EMPTY_ROOM_MILLIS = 120_000;
    private static final Permission[] NEEDED = {Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT, Permission.VOICE_SPEAK,
            Permission.VOICE_MOVE_OTHERS, Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES};

    private final GuildConfig config;
    private final GuildModules modules;
    private final LinkStore links;
    private final Supplier<JDA> jda;
    private final Supplier<List<Place>> places;
    private final Consumer<String> warn;
    /** Servers where a channel is being made right now. */
    private final Set<String> making = ConcurrentHashMap.newKeySet();
    /** "server:member" of moves Discord has not answered yet. */
    private final Set<String> moving = ConcurrentHashMap.newKeySet();
    private final Set<String> told = ConcurrentHashMap.newKeySet();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> emptySince = new HashMap<>();

    /** @param places everyone who can be heard in the game; may block */
    public NearbyVoice(GuildConfig config, GuildModules modules, LinkStore links, Supplier<JDA> jda, Supplier<List<Place>> places,
                       Consumer<String> warn) {
        this.config = config;
        this.modules = modules;
        this.links = links;
        this.jda = jda;
        this.places = places;
        this.warn = warn;
    }

    /** What the bot still may not do in this server, by name; empty when all is well. */
    public static List<String> missing(Guild guild) {
        List<String> out = new ArrayList<>();
        for (Permission p : NEEDED) if (!guild.getSelfMember().hasPermission(p)) out.add(p.getName());
        return out;
    }

    /** True for the lobby and the rooms of this feature. */
    public static boolean owns(GuildConfig config, String guildId, String channelId) {
        return channelId.equals(config.id(guildId, NearbyRules.LOBBY)) || config.ids(guildId, NearbyRules.ROOMS).contains(channelId);
    }

    public void tick() {
        JDA current = jda.get();
        if (current == null || current.getStatus() != JDA.Status.CONNECTED) return;
        List<Place> seen = null;
        for (Guild guild : current.getGuilds()) {
            String id = guild.getId();
            boolean on = modules.isOn(id, VoiceCommand.MODULE) && config.flag(id, NearbyRules.SWITCH, false);
            if (!on) {
                remove(guild);
                continue;
            }
            if (making.contains(id)) continue;
            List<String> missing = missing(guild);
            if (!missing.isEmpty()) {
                if (warned.add(id)) warn.accept("Voice by distance can't work in " + guild.getName() + ". The bot needs: " + String.join(", ", missing));
                continue;
            }
            warned.remove(id);
            VoiceChannel lobby = lobby(guild);
            if (lobby == null) {
                make(guild, null);
                continue;
            }
            List<VoiceChannel> rooms = rooms(guild);
            if (anyone(lobby) || rooms.stream().anyMatch(NearbyVoice::anyone)) {
                if (seen == null) seen = places.get();
                arrange(guild, lobby, rooms, seen);
            }
            tidy(guild, rooms);
        }
    }

    private static boolean anyone(VoiceChannel channel) {
        return channel.getMembers().stream().anyMatch(m -> !m.getUser().isBot());
    }

    private VoiceChannel lobby(Guild guild) {
        String id = config.id(guild.getId(), NearbyRules.LOBBY);
        return id.isEmpty() ? null : guild.getVoiceChannelById(id);
    }

    private List<VoiceChannel> rooms(Guild guild) {
        List<VoiceChannel> out = new ArrayList<>();
        for (String id : config.ids(guild.getId(), NearbyRules.ROOMS)) {
            VoiceChannel room = guild.getVoiceChannelById(id);
            if (room != null) out.add(room);
        }
        return out;
    }

    private void arrange(Guild guild, VoiceChannel lobby, List<VoiceChannel> rooms, List<Place> seen) {
        Map<UUID, Place> byPlayer = new HashMap<>();
        for (Place p : seen) byPlayer.put(p.player(), p);
        List<NearbyRules.Spot> spots = new ArrayList<>();
        Map<Member, String> where = new HashMap<>();
        List<VoiceChannel> all = new ArrayList<>(rooms);
        all.add(lobby);
        for (VoiceChannel channel : all) {
            String room = channel.equals(lobby) ? null : channel.getId();
            for (Member member : channel.getMembers()) {
                if (member.getUser().isBot()) continue;
                where.put(member, channel.getId());
                UUID player = links.getUuidByDiscordId(member.getId());
                if (player == null) {
                    if (room == null) explain(lobby, member);
                    continue;
                }
                Place p = byPlayer.get(player);
                if (p != null) spots.add(new NearbyRules.Spot(member.getId(), p.world(), p.x(), p.y(), p.z(), room));
            }
        }
        int blocks = (int) config.number(guild.getId(), NearbyRules.BLOCKS, NearbyRules.DEFAULT_BLOCKS, NearbyRules.MIN_BLOCKS, NearbyRules.MAX_BLOCKS);
        NearbyRules.Plan plan = NearbyRules.plan(spots, rooms.stream().map(VoiceChannel::getId).toList(), blocks);
        where.forEach((member, now) -> {
            // A group without a room stays where it is until the new one is there, unless it would never come.
            if (plan.waiting(member.getId()) && rooms.size() < NearbyRules.MAX_ROOMS) return;
            String target = plan.roomOf(member.getId());
            VoiceChannel to = target == null ? lobby : guild.getVoiceChannelById(target);
            if (to != null && !to.getId().equals(now)) move(guild, member, to);
        });
        if (!plan.without().isEmpty() && rooms.size() < NearbyRules.MAX_ROOMS) make(guild, lobby);
    }

    private void move(Guild guild, Member member, VoiceChannel to) {
        String key = guild.getId() + ":" + member.getId();
        if (!moving.add(key)) return;
        try {
            // Failing is normal when they hang up at that moment; the next round looks again.
            guild.moveVoiceMember(member, to).queue(ok -> moving.remove(key), err -> moving.remove(key));
        } catch (RuntimeException e) {
            moving.remove(key);
        }
    }

    /** One line in the lobby's own chat for whoever is not linked yet: without it nothing happens and nobody knows why. */
    private void explain(VoiceChannel lobby, Member member) {
        if (!lobby.canTalk() || !told.add(member.getId())) return;
        lobby.sendMessage(member.getAsMention() + " I don't know your Minecraft character yet. Use `/link` here on Discord, and I put you together with the"
                + " players near you.").queue(ok -> { }, err -> { });
    }

    /** Makes the lobby, or with a lobby one more room next to it. */
    private void make(Guild guild, VoiceChannel lobby) {
        String id = guild.getId();
        if (!making.add(id)) return;
        try {
            Category category = lobby != null ? lobby.getParentCategory() : config.category(guild, VoiceRules.CATEGORY);
            String name = lobby == null ? "🎧 Nearby voice" : "Nearby " + (rooms(guild).size() + 1);
            var create = category != null ? category.createVoiceChannel(name) : guild.createVoiceChannel(name);
            create.addMemberPermissionOverride(guild.getSelfMember().getIdLong(),
                            EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT, Permission.VOICE_MOVE_OTHERS, Permission.MANAGE_CHANNEL),
                            EnumSet.noneOf(Permission.class))
                    // Nobody is heard in the lobby, and nobody can listen in on a room: only the bot moves people there.
                    .addRolePermissionOverride(guild.getPublicRole().getIdLong(), EnumSet.noneOf(Permission.class),
                            EnumSet.of(lobby == null ? Permission.VOICE_SPEAK : Permission.VOICE_CONNECT))
                    .reason("Voice by distance")
                    .queue(made -> {
                        if (lobby == null) {
                            config.set(id, NearbyRules.LOBBY, made.getId());
                        } else {
                            List<String> ids = config.ids(id, NearbyRules.ROOMS);
                            ids.add(made.getId());
                            config.setIds(id, NearbyRules.ROOMS, ids);
                        }
                        making.remove(id);
                    }, err -> failed(guild, err));
        } catch (RuntimeException e) {
            failed(guild, e);
        }
    }

    private void failed(Guild guild, Throwable e) {
        if (warned.add(guild.getId())) warn.accept("Voice by distance couldn't make a channel in " + guild.getName() + ": " + e.getMessage());
        making.remove(guild.getId());
    }

    /** Deletes rooms that stood empty for a while, and forgets the ones someone deleted. */
    private void tidy(Guild guild, List<VoiceChannel> rooms) {
        if (making.contains(guild.getId())) return;
        long now = System.currentTimeMillis();
        List<String> keep = new ArrayList<>();
        for (VoiceChannel room : rooms) {
            if (anyone(room)) {
                emptySince.remove(room.getId());
            } else if (now - emptySince.computeIfAbsent(room.getId(), k -> now) > EMPTY_ROOM_MILLIS) {
                emptySince.remove(room.getId());
                room.delete().reason("Nobody talks here any more").queue(ok -> { }, err -> { });
                continue;
            }
            keep.add(room.getId());
        }
        if (!keep.equals(config.ids(guild.getId(), NearbyRules.ROOMS))) config.setIds(guild.getId(), NearbyRules.ROOMS, keep);
    }

    /** Switched off: takes away the channels it made. */
    private void remove(Guild guild) {
        String id = guild.getId();
        VoiceChannel lobby = lobby(guild);
        List<VoiceChannel> rooms = rooms(guild);
        if (making.contains(id) || (lobby == null && rooms.isEmpty()) || !guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL)) return;
        if (lobby != null) rooms.add(lobby);
        for (VoiceChannel channel : rooms) channel.delete().reason("Voice by distance is off").queue(ok -> { }, err -> { });
        config.set(id, NearbyRules.LOBBY, "");
        config.setIds(id, NearbyRules.ROOMS, List.of());
    }
}
