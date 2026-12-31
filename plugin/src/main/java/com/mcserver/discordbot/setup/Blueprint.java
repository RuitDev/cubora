package com.mcserver.discordbot.setup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every role, category and channel {@code /setup} can make, and for whom. The answers ({@link SetupChoices}) pick
 * the parts, a {@link Look} gives them their names, emojis and colours, and {@link #compose} returns an ordinary
 * {@link Theme} for the planner and the builder. Pure data and rules, no Discord types.
 */
public final class Blueprint {

    /** Who the Discord server is for. */
    public enum Audience {
        FRIENDS("friends", "👋", "My friends", "A private place for people you know."),
        COMMUNITY("community", "🌍", "A community", "Anyone can join. Tickets, finding a team, trading and events."),
        LARGE("large", "🏰", "A larger server", "Everything, with more voice rooms and giveaways."),
        FANS("fans", "🎬", "My viewers", "For a channel or stream. Video news, clips, fan art and chat.");

        private final String key;
        private final String emoji;
        private final String label;
        private final String about;

        Audience(String key, String emoji, String label, String about) {
            this.key = key;
            this.emoji = emoji;
            this.label = label;
            this.about = about;
        }

        public String key() { return key; }
        public String emoji() { return emoji; }
        public String label() { return label; }
        public String about() { return about; }

        /** What is ticked before the admin changes anything: the small server, and the extras such a server usually wants. */
        public Set<String> usualUses() {
            Set<String> out = new LinkedHashSet<>();
            USES.stream().filter(Use::basic).forEach(use -> out.add(use.key()));
            switch (this) {
                case FRIENDS -> {
                    out.remove("tickets");
                    out.add("memes");
                }
                case COMMUNITY -> out.addAll(List.of("memes", "help", "commands", "team", "market", "events", "helpers", "modlog"));
                case LARGE -> USES.stream().filter(use -> !use.group().equals("Videos")).forEach(use -> out.add(use.key()));
                case FANS -> out.addAll(List.of("videos", "fanart", "events"));
            }
            return out;
        }
    }

    /** One thing the admin can switch. The key is one of {@link Theme#FEATURES}, the group is the heading it stands under. */
    public record Use(String key, String emoji, String label, String about, String group) {
        /** Part of every new server unless it is switched off; all others are extras. */
        public boolean basic() {
            return group.equals(BASICS);
        }
    }

    public static final String BASICS = "Basics";

    public static final List<Use> USES = List.of(
            new Use("bridge", "⛏️", "Minecraft chat", "Game chat and Discord chat in one channel", BASICS),
            new Use("suggestions", "💡", "Suggestions", "Members write an idea and everyone votes", BASICS),
            new Use("tickets", "🎫", "Tickets", "A button that opens a private chat with staff", BASICS),
            new Use("voice", "🔊", "Voice rooms", "Three rooms to talk in while you play", BASICS),
            new Use("memes", "😂", "Memes", "A channel for funny pictures", "Community"),
            new Use("help", "❓", "Questions", "A public channel to ask for help", "Community"),
            new Use("commands", "🤖", "Bot commands", "Keeps commands out of the chat", "Community"),
            new Use("team", "🤝", "Find a team", "Look for people to play with", "Minecraft"),
            new Use("market", "💰", "Trading", "Buy and sell with other players", "Minecraft"),
            new Use("events", "🎉", "Events", "What is coming up", "Events"),
            new Use("giveaways", "🎁", "Giveaways", "Win something", "Events"),
            new Use("videos", "📺", "Videos and streams", "New videos, and who is live", "Videos"),
            new Use("fanart", "🎨", "Fan art", "Viewers show what they made", "Videos"),
            new Use("morevoice", "🎧", "More voice rooms", "Two more rooms", "Bigger server"),
            new Use("helpers", "🧭", "Helper rank", "A rank below moderator", "Bigger server"),
            new Use("modlog", "🧾", "Moderation log", "Its own staff channel, apart from the server log", "Bigger server"));

    /** The key of the one shared chat channel. */
    public static final String CHAT = "chat";
    /** The first category. Only the bot and admins write in it. */
    static final String INFO = "info";
    /** The first channel: how to join, and how the server is. */
    static final String WELCOME = "welcome";
    /** The live status had a channel of its own in older builds. Now it stands under the welcome message. */
    static final String STATUS = "status";
    static final String LINKS = "links";
    static final String SUGGESTIONS = "suggestions";
    /** The category that holds the chat. */
    public static final String TALK = "talk";
    /** The category of the voice rooms, and its first room. */
    public static final String VOICE = "voice-rooms";
    public static final String FIRST_VOICE = "lounge";
    static final String STAFF = "staff";

    /** Parts of older builds. A theme file may still name them; it changes nothing. */
    private static final Set<String> RETIRED = Set.of(STATUS);

    /** What some parts were called before, to find them on a server an older version built. */
    static final java.util.Map<String, String> OLD_NAMES = java.util.Map.of(LINKS, "cubora", "help", "support", INFO, "start-here");

    /** @param use the {@link Use} it belongs to, or blank for a part every server has */
    private record RolePart(String key, String name, String emoji, String color, boolean hoist, boolean staff, String use,
                            List<String> permissions) { }

    private record ChannelPart(String key, String name, String emoji, Theme.Kind kind, Theme.Access access, String use, String topic) { }

    private record CategoryPart(String key, String name, String emoji, Theme.Access access, List<ChannelPart> channels) { }

    /** The owner is red in every look. */
    static final String OWNER_COLOR = "#e74c3c";

    private static final List<RolePart> ROLES = List.of(
            new RolePart("owner", "Owner", "👑", OWNER_COLOR, true, true, "", List.of()),
            new RolePart("admin", "Admin", "🛡️", "#e67e22", true, true, "",
                    List.of("MESSAGE_MANAGE", "KICK_MEMBERS", "BAN_MEMBERS", "MODERATE_MEMBERS", "VIEW_AUDIT_LOGS", "NICKNAME_MANAGE")),
            new RolePart("moderator", "Moderator", "🔨", "#3498db", true, true, "",
                    List.of("MESSAGE_MANAGE", "KICK_MEMBERS", "MODERATE_MEMBERS")),
            new RolePart("helper", "Helper", "🤝", "#1abc9c", true, true, "helpers", List.of("MESSAGE_MANAGE")),
            new RolePart("vip", "VIP", "💎", "#ffd54a", true, false, "", List.of()),
            new RolePart("linked", "Linked", "🔗", "#2ecc71", false, false, "", List.of()),
            new RolePart("member", "Member", "🌿", "#a8b5c2", false, false, "", List.of()),
            new RolePart("bot", "Bot", "🤖", "#9b59b6", false, false, "", List.of()));

    private static final List<CategoryPart> CATEGORIES = List.of(
            new CategoryPart(INFO, "Info", "📌", Theme.Access.PUBLIC, List.of(
                    news(WELCOME, "server-ip", "📍", "How to join, on a PC, phone or console."),
                    news("rules", "rules", "📜", "Short and fair. Read them once."),
                    news("announcements", "announcements", "📣", "News about the server. Only admins write here."),
                    news(LINKS, "made-with-cubora", "💠", "What this server runs on, and how to get your own."))),
            new CategoryPart("event-area", "Events", "🎉", Theme.Access.PUBLIC, List.of(
                    read("events", "events", "🎉", "events", "What is coming up."),
                    read("giveaways", "giveaways", "🎁", "giveaways", "Win something."))),
            new CategoryPart("videos", "Videos", "🎬", Theme.Access.PUBLIC, List.of(
                    read("new-videos", "new-videos", "📺", "videos", "New videos land here."),
                    read("live-now", "live-now", "🔴", "videos", "Streams that are on right now."),
                    text("fan-art", "fan-art", "🎨", "fanart", "Show what you made."))),
            new CategoryPart(TALK, "Social", "💬", Theme.Access.PUBLIC, List.of(
                    text(CHAT, "general", "💬", "", "The main chat, and where new people are greeted. With Minecraft chat on, players in the game read and write here too."),
                    text(SUGGESTIONS, "suggestions", "💡", "suggestions", "Write your idea here. The bot turns it into a vote."),
                    text("memes", "memes", "😂", "memes", "Only the good ones."),
                    text("commands", "commands", "🤖", "commands", "Bot commands go here, so the chat stays clean."))),
            new CategoryPart("game", "Minecraft", "⛏️", Theme.Access.PUBLIC, List.of(
                    text("find-a-team", "find-a-team", "🤝", "team", "Look for people to play with."),
                    text("market", "market", "💰", "market", "Buy, sell and trade."))),
            new CategoryPart("support", "Support", "🛟", Theme.Access.PUBLIC, List.of(
                    read("tickets", "tickets", "🎫", "tickets", "Need staff in private? Press a button."),
                    text("help", "questions", "❓", "help", "Ask, and somebody will answer."))),
            new CategoryPart(VOICE, "Voice", "🔊", Theme.Access.PUBLIC, List.of(
                    voice(FIRST_VOICE, "Voice I", "🔊", "voice"),
                    voice("mining", "Voice II", "🔊", "voice"),
                    voice("building", "Voice III", "🔊", "voice"),
                    voice("adventure", "Voice IV", "🔊", "morevoice"),
                    voice("fifth-room", "Voice V", "🔊", "morevoice"))),
            new CategoryPart(STAFF, "Staff", "🔒", Theme.Access.STAFF, List.of(
                    staff("staff-chat", "staff-chat", "🗝️", "", "Only staff can see this."),
                    staff("mod-logs", "mod-logs", "🧾", "modlog", "Moderation and AutoMod."),
                    staff("logs", "logs", "🗂️", "", "Everything that happens on this Discord server."))));

    private Blueprint() { }

    private static ChannelPart text(String key, String name, String emoji, String use, String topic) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.PUBLIC, use, topic);
    }

    private static ChannelPart read(String key, String name, String emoji, String use, String topic) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.READ_ONLY, use, topic);
    }

    private static ChannelPart news(String key, String name, String emoji, String topic) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.NEWS, "", topic);
    }

    private static ChannelPart staff(String key, String name, String emoji, String use, String topic) {
        return new ChannelPart(key, name, emoji, Theme.Kind.TEXT, Theme.Access.STAFF, use, topic);
    }

    private static ChannelPart voice(String key, String name, String emoji, String use) {
        return new ChannelPart(key, name, emoji, Theme.Kind.VOICE, Theme.Access.PUBLIC, use, "");
    }

    private static boolean wanted(SetupChoices choices, String use) {
        return use.isEmpty() || choices.uses().contains(use);
    }

    public static Set<String> roleKeys() {
        Set<String> keys = new LinkedHashSet<>();
        ROLES.forEach(r -> keys.add(r.key()));
        return keys;
    }

    /** Keys of every role, category and channel: what a look may give a name or an emoji. */
    public static Set<String> keys() {
        Set<String> keys = roleKeys();
        CATEGORIES.forEach(c -> {
            keys.add(c.key());
            c.channels().forEach(ch -> keys.add(ch.key()));
        });
        keys.addAll(RETIRED);
        return keys;
    }

    /** The main chat as this look writes it: how a theme is shown when one is chosen. */
    public static String sample(Look look) {
        CategoryPart talk = CATEGORIES.stream().filter(c -> c.key().equals(TALK)).findFirst().orElseThrow();
        return channelName(look, talk.channels().stream().filter(c -> c.key().equals(CHAT)).findFirst().orElseThrow());
    }

    private static String channelName(Look look, ChannelPart part) {
        String styled = part.kind() == Theme.Kind.VOICE ? look.voice(part.key(), part.emoji(), part.name())
                : look.text(part.key(), part.emoji(), part.name());
        return Theme.channelName(styled, part.kind());
    }

    /** The server these answers and this look describe, before the admin's own renames. */
    public static Theme compose(SetupChoices choices, Look look) {
        List<Theme.RoleDef> roles = new ArrayList<>();
        for (RolePart part : ROLES) {
            if (!wanted(choices, part.use())) continue;
            roles.add(new Theme.RoleDef(part.key(), look.role(part.key(), part.emoji(), part.name()),
                    part.key().equals("owner") ? ThemeLoader.color(OWNER_COLOR) : look.roleColor(part.key(), part.color()), part.hoist(), part.staff(), part.permissions()));
        }
        List<Theme.CategoryDef> categories = new ArrayList<>();
        Set<String> kept = new LinkedHashSet<>();
        for (CategoryPart category : CATEGORIES) {
            List<Theme.ChannelDef> channels = new ArrayList<>();
            for (ChannelPart part : category.channels()) {
                if (!wanted(choices, part.use())) continue;
                channels.add(new Theme.ChannelDef(part.key(), channelName(look, part), part.kind(), part.topic(), part.access(), ""));
                kept.add(part.key());
            }
            if (channels.isEmpty()) continue;
            kept.add(category.key());
            categories.add(new Theme.CategoryDef(category.key(), look.category(category.key(), category.emoji(), category.name()),
                    category.access(), "", List.copyOf(channels)));
        }
        roles.forEach(r -> kept.add(r.key()));

        Map<String, String> bindings = new LinkedHashMap<>();
        bind(bindings, kept, "welcome-channel", CHAT);
        bind(bindings, kept, "goodbye-channel", CHAT);
        bind(bindings, kept, "rules-channel", "rules");
        if (choices.uses().contains("bridge")) bind(bindings, kept, "bridge-channel", CHAT);
        bind(bindings, kept, "log-channel", "mod-logs", "logs");
        bind(bindings, kept, "event-log-channel", "logs");
        bind(bindings, kept, "report-channel", "mod-logs", "logs");
        bind(bindings, kept, "suggestion-channel", SUGGESTIONS);
        if (kept.contains("tickets")) bind(bindings, kept, "ticket-category", "support");
        bind(bindings, kept, "ticket-staff-role", "moderator", "admin");
        bind(bindings, kept, "member-role", "member");
        bind(bindings, kept, "linked-role", "linked");
        bind(bindings, kept, "bot-role", "bot");

        ThemeRules.requireDistinctNames(roles, categories);
        return new Theme(look.id(), look.name(), look.description(), List.copyOf(roles), List.copyOf(categories), Map.copyOf(bindings));
    }

    /** Points the setting at the first of these parts that is being made. */
    private static void bind(Map<String, String> bindings, Set<String> kept, String setting, String... keys) {
        for (String key : keys) {
            if (kept.contains(key)) {
                bindings.put(setting, key);
                return;
            }
        }
    }
}
