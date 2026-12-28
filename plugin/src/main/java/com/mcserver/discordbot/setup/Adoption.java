package com.mcserver.discordbot.setup;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Recognises a Discord server that Cubora built when this Minecraft server knows nothing about it: the same bot on a new
 * server. The marks are the locked channels at the top and the channels with an entry for the bot itself, and then the
 * names of the parts. {@link #match} only reads.
 */
final class Adoption {

    /** @param choices the answers that fit best. @param result what is there, as if a build had found it */
    record Found(SetupChoices choices, SetupPlanner.Plan plan, ServerBuilder.Result result) { }

    private Adoption() { }

    /** The setting a locked channel with this name belongs to, or null. */
    static String infoKey(String name) {
        if (name.startsWith("📍 IP: ")) return SetupService.ADDRESS_CHANNEL;
        if (name.startsWith("📱 Bedrock: ")) return SetupService.BEDROCK_CHANNEL;
        if (name.startsWith("🧩 Version: ")) return SetupService.VERSION_CHANNEL;
        if (name.startsWith("🟢 Playing: ") || name.equals(ServerCounter.OFFLINE)) return SetupService.PLAYERS_CHANNEL;
        return null;
    }

    static Map<String, String> infoChannels(Guild guild) {
        Map<String, String> out = new LinkedHashMap<>();
        for (VoiceChannel channel : guild.getVoiceChannels()) {
            String key = infoKey(channel.getName());
            if (key != null && channel.getPermissionOverride(guild.getSelfMember()) != null) out.putIfAbsent(key, channel.getId());
        }
        return out;
    }

    /** The text channels with an entry for the bot, as /setup gives the ones only the bot and staff write in. */
    static Set<String> ownChannels(Guild guild) {
        Set<String> out = new LinkedHashSet<>();
        for (TextChannel channel : guild.getTextChannels()) {
            if (channel.getPermissionOverride(guild.getSelfMember()) != null) out.add(channel.getId());
        }
        return out;
    }

    /** Without the locked channels: several of the bot's own channels carry the names of parts. */
    static boolean looksBuilt(ThemeLoader.Library library, ServerMatch.Snapshot server, Set<String> own) {
        if (own.size() < 3) return false;
        Found found = match(library, server);
        long marked = found.result().ids().values().stream().filter(own::contains).count();
        return marked >= 3 && found.result().ids().size() >= 6;
    }

    static Found match(ThemeLoader.Library library, ServerMatch.Snapshot server) {
        // First which look: the one whose names are found most often, with every part asked for.
        List<String> looks = new ArrayList<>();
        library.looks().forEach(look -> looks.add(look.id()));
        library.layouts().forEach(layout -> looks.add(layout.id()));
        Set<String> everyUse = new LinkedHashSet<>();
        Blueprint.USES.forEach(use -> everyUse.add(use.key()));
        SetupChoices all = new SetupSession("adopt", "", null).choices.withUses(everyUse);
        SetupChoices best = null;
        SetupPlanner.Plan widest = null;
        long score = -1;
        for (String look : looks) {
            Theme theme = library.theme(all.withLook(look));
            if (theme == null) continue;
            SetupPlanner.Plan plan = plan(theme, server);
            long points = plan.items().stream().filter(i -> i.match() != null)
                    .mapToLong(i -> i.match().currentName().equals(i.name()) ? 3 : 1).sum();
            if (points > score) {
                score = points;
                best = all.withLook(look);
                widest = plan;
            }
        }
        if (best == null) throw new IllegalStateException("No theme is installed.");
        // Then the answers, from which parts exist.
        Set<String> there = new LinkedHashSet<>();
        for (SetupPlanner.Item item : widest.items()) if (item.match() != null) there.add(item.key());
        SetupChoices choices = choices(best, there);
        SetupPlanner.Plan plan = plan(library.theme(choices), server);
        Map<String, String> ids = new LinkedHashMap<>();
        Map<String, MadeItems.Made> made = new LinkedHashMap<>();
        for (SetupPlanner.Item item : plan.items()) {
            if (item.match() == null) continue;
            ids.put(item.key(), item.match().id());
            // With the theme's name: what an admin renamed since then is left alone by later builds.
            made.put(item.key(), new MadeItems.Made(item.match().id(), item.name()));
        }
        return new Found(choices, plan, new ServerBuilder.Result(List.of(), List.of(), List.of(), List.of(), List.of(), ids, made, Set.of()));
    }

    private static SetupPlanner.Plan plan(Theme theme, ServerMatch.Snapshot server) {
        return SetupPlanner.plan(theme, Set.copyOf(Theme.FEATURES), new ServerMatch(server, MadeItems.NONE, null, false));
    }

    /** The part that shows an extra was there. */
    private static final Map<String, String> SIGNS = Map.ofEntries(Map.entry("memes", "memes"), Map.entry("help", "help"), Map.entry("commands", "commands"),
            Map.entry("team", "find-a-team"), Map.entry("market", "market"), Map.entry("events", "events"), Map.entry("giveaways", "giveaways"),
            Map.entry("videos", "new-videos"), Map.entry("fanart", "fan-art"), Map.entry("morevoice", "adventure"), Map.entry("helpers", "helper"),
            Map.entry("modlog", "mod-logs"));

    /**
     * The extras that are there now, and always the basics: one that is missing was lost at some point, and a build
     * from these answers would leave it out for good.
     */
    static SetupChoices choices(SetupChoices start, Set<String> there) {
        Blueprint.Audience audience = there.contains("new-videos") ? Blueprint.Audience.FANS
                : there.contains("find-a-team") || there.contains("giveaways") || there.contains("mod-logs") ? Blueprint.Audience.COMMUNITY
                : Blueprint.Audience.FRIENDS;
        Set<String> uses = new LinkedHashSet<>();
        for (Blueprint.Use use : Blueprint.USES) if (use.basic() || there.contains(SIGNS.get(use.key()))) uses.add(use.key());
        return start.withAudience(audience).withUses(uses);
    }

    /** The address in the name of the locked channel, or blank. */
    static String address(Guild guild, String channelId) {
        VoiceChannel channel = channelId == null ? null : guild.getVoiceChannelById(channelId);
        if (channel == null || !channel.getName().startsWith("📍 IP: ")) return "";
        String address = channel.getName().substring("📍 IP: ".length()).strip();
        return ServerAddress.problem(address) == null ? address : "";
    }

    /**
     * Finds the bot's own welcome and status messages again, so that they are edited and not posted twice.
     *
     * @param places channel ids; what is found first counts, and a message that is known already stays
     */
    static void findMessages(Guild guild, SetupService service, List<String> places, Runnable last) {
        if (places.isEmpty()) {
            last.run();
            return;
        }
        Runnable then = () -> findMessages(guild, service, places.subList(1, places.size()), last);
        GuildChannel channel = guild.getGuildChannelById(places.get(0));
        if (!(channel instanceof TextChannel text) || !text.canTalk()) {
            then.run();
            return;
        }
        String self = guild.getSelfMember().getId();
        text.getHistory().retrievePast(50).queue(messages -> {
            // Newest first, so the last one that fits is the oldest: the message the build posted.
            String join = null;
            String status = null;
            for (Message message : messages) {
                if (!message.getAuthor().getId().equals(self) || message.getEmbeds().isEmpty()) continue;
                MessageEmbed embed = message.getEmbeds().get(0);
                String place = channel.getId() + "/" + message.getId();
                if (embed.getFooter() != null && ServerCounter.MARK.equals(embed.getFooter().getText())) status = place;
                else if (SetupContent.isJoinTitle(embed.getTitle())) join = place;
            }
            // A build that ran meanwhile has posted newer ones.
            if (join != null && service.setting(guild.getId(), SetupContent.JOIN_MESSAGE).isBlank()) service.setSetting(guild.getId(), SetupContent.JOIN_MESSAGE, join);
            if (status != null && service.setting(guild.getId(), ServerCounter.STATUS_PLACE).isBlank()) service.setSetting(guild.getId(), ServerCounter.STATUS_PLACE, status);
            then.run();
        }, error -> then.run());
    }
}
