package com.mcserver.discordbot.game.settings;

import com.mcserver.discordbot.cross.DiscordSettings;
import com.mcserver.discordbot.cross.GuildOptions;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.FeatureList;
import com.mcserver.discordbot.settings.ModuleManager;
import com.mcserver.discordbot.settings.ModuleSide;
import com.mcserver.discordbot.settings.SettingDefinition;
import com.mcserver.discordbot.settings.SettingsAdmin;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The {@code /settings} screens: the features in the launcher's categories with a page of settings each, the settings
 * of every world, and those of every Discord server of the bot. Every click is checked against the permission again
 * (it may have been taken away while the menu was open), and every change goes the same way as the command, so the
 * launcher, the game and Discord always change the same value. A screen opens again with live values after each click.
 */
public final class SettingsMenus {

    public static final String PERMISSION = "cubora.settings";

    /** Settings that are a word out of a few; they get a button for each. */
    private static final Map<String, List<String>> WORDS = Map.of(
            "hub.season", List.of("auto", "spring", "summer", "autumn", "winter", "off"),
            "bridge.console", List.of("off", "staff", "everyone"),
            "panel.colour", List.of("gold", "aqua", "green", "red", "light_purple", "blue", "yellow", "white"));

    private static final Map<String, Material> CATEGORY_ICONS = Map.ofEntries(
            Map.entry("mainrules", Material.TOTEM_OF_UNDYING), Map.entry("basics", Material.RED_BED), Map.entry("gifts", Material.CHEST), Map.entry("travel", Material.COMPASS),
            Map.entry("games", Material.SLIME_BALL), Map.entry("chaos", Material.LAVA_BUCKET), Map.entry("social", Material.WRITABLE_BOOK), Map.entry("money", Material.GOLD_INGOT),
            Map.entry("goals", Material.EXPERIENCE_BOTTLE), Map.entry("protect", Material.SHIELD), Map.entry("modes", Material.DIAMOND_SWORD),
            Map.entry("staff", Material.COMMAND_BLOCK), Map.entry("extra", Material.REDSTONE), Map.entry("discord", Material.BELL),
            Map.entry("link", Material.LEAD));

    private final SettingsAdmin admin;
    private final Supplier<List<WorldsModule.View>> worlds;
    private final WorldChange changeWorld;
    private final Supplier<DiscordSettings> discord;
    private final Background background;
    /** Why the last change did not work, until the next screen shows it. */
    private final Map<UUID, String> problems = new HashMap<>();

    /** Changes one thing in one world. */
    public interface WorldChange {
        ModuleManager.Result apply(String world, String what, String value, String actor);
    }

    /** Runs work on the database thread and hands its result back on the main thread; null when it failed. */
    public interface Background {
        <T> void run(Supplier<T> work, java.util.function.Consumer<T> then);
    }

    /** @param discord gives null while the bot is not set up */
    public SettingsMenus(SettingsAdmin admin, Supplier<List<WorldsModule.View>> worlds, WorldChange changeWorld, Supplier<DiscordSettings> discord, Background background) {
        this.admin = admin;
        this.worlds = worlds;
        this.changeWorld = changeWorld;
        this.discord = discord;
        this.background = background;
    }

    // ---- the first screen ----------------------------------------------------------------------------

    public void openRoot(Player viewer) {
        if (!allowed(viewer)) return;
        Dialogs.Screen screen = screen(viewer, "Server settings");
        for (FeatureList.Category c : FeatureList.categories(admin.registry())) {
            screen.button(c.name(), c.text(), CATEGORY_ICONS.getOrDefault(c.id(), Material.CHEST), p -> openCategory(p, c));
        }
        for (WorldsModule.View w : worlds.get()) screen.button("World: " + w.name(), Material.GRASS_BLOCK, p -> openWorld(p, w.id()));
        screen.button("Your Discord", Material.NAME_TAG, this::openDiscord);
        screen.back(p -> p.performCommand("settings")).open(viewer);
    }

    // ---- features ------------------------------------------------------------------------------------

    private void openCategory(Player viewer, FeatureList.Category category) {
        if (!allowed(viewer)) return;
        Dialogs.Screen screen = screen(viewer, category.name());
        for (FeatureList.Feature f : category.features()) {
            SettingsAdmin.ModuleRow row = admin.row(f.id());
            if (row == null) continue;
            // A feature with settings of its own opens them; its switch is on top there.
            screen.toggle(f.name(), about(row, f), row.status() == SettingsAdmin.Status.ON, p -> {
                if (row.extraSettings() > 0) openFeature(p, f.id(), q -> openCategory(q, category));
                else flip(p, row.module().enabledKey(), q -> openCategory(q, category));
            });
        }
        screen.back(this::openRoot).open(viewer);
    }

    private String about(SettingsAdmin.ModuleRow row, FeatureList.Feature words) {
        StringBuilder out = new StringBuilder(words.text());
        String state = state(row);
        if (state != null) out.append('\n').append(state);
        for (String extra : admin.relations(row.module().id(), row.status())) if (!extra.strip().startsWith("Commands:")) out.append('\n').append(extra.strip());
        return out.toString();
    }

    /** What is worth knowing besides on and off, or null. */
    private static String state(SettingsAdmin.ModuleRow row) {
        return switch (row.status()) {
            case ON, OFF -> null;
            case UNAVAILABLE -> row.module().side() == ModuleSide.MINECRAFT ? "Not available in this build." : "Needs the Discord bot to be running.";
            default -> "It is on, but " + SettingsAdmin.statusText(row.status()) + ".";
        };
    }

    private void openFeature(Player viewer, String id, Consumer<Player> back) {
        SettingsAdmin.ModuleRow row = admin.row(id);
        if (row == null || !allowed(viewer)) return;
        FeatureList.Feature words = FeatureList.of(row.module());
        Consumer<Player> again = p -> openFeature(p, id, back);
        Dialogs.Screen screen = screen(viewer, words.name()).text(words.text());
        if (state(row) != null) screen.text(state(row));
        screen.toggle(words.name(), row.enabled(), p -> flip(p, row.module().enabledKey(), again));
        for (SettingsAdmin.SettingRow s : admin.settingsOf(id)) {
            SettingDefinition def = s.def();
            switch (def.type()) {
                case BOOLEAN -> screen.toggle(name(def), def.description(), Boolean.parseBoolean(s.value()), p -> flip(p, def.key(), again));
                case INT -> screen.button(name(def) + ": " + s.value(), def.description(), Material.REPEATER, p -> openNumber(p, def, s.value(), again));
                case STRING -> screen.button(name(def) + ": " + cut(s.value()), def.description(), Material.NAME_TAG, p -> openText(p, def, s.value(), again));
            }
        }
        screen.columns(1).back(back).open(viewer);
    }

    /** The key without the feature's name, as words: "homes.default-limit" is "Default limit". */
    private static String name(SettingDefinition def) {
        String words = def.key().substring(def.key().indexOf('.') + 1).replace('-', ' ').replace('.', ' ');
        return capital(words);
    }

    private static String capital(String word) {
        return word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    private static String cut(String value) {
        return value.isEmpty() ? "empty" : value.length() > 20 ? value.substring(0, 20) + "..." : value;
    }

    private void openNumber(Player viewer, SettingDefinition def, String value, Consumer<Player> back) {
        screen(viewer, name(def)).text(def.description()).field("value", def.min() + " to " + def.max(), value)
                .submit("Save", Material.LIME_DYE, (p, typed) -> {
                    if (!allowed(p)) return;
                    ModuleManager.Result result = admin.set(def.key(), typed.getOrDefault("value", ""), p.getName());
                    say(p, result);
                    if (result.ok()) back.accept(p);
                    else openNumber(p, def, value, back);
                })
                .button("Use the default", Material.PAPER, p -> reset(p, def, back)).back(back).open(viewer);
    }

    private void openText(Player viewer, SettingDefinition def, String value, Consumer<Player> back) {
        if (!WORDS.containsKey(def.key()) && Screens.fits(value)) {
            Screens.type(viewer, name(def), def.description(), "Text", value, (int) def.max(), "Save", (p, text) -> save(p, def, text, back), back,
                    screen -> screen.button("Use the default", Material.PAPER, p -> reset(p, def, back)));
            return;
        }
        Dialogs.Screen screen = screen(viewer, name(def)).text(def.description());
        List<String> words = WORDS.get(def.key());
        if (words != null) {
            for (String w : words) screen.button(capital(w).replace('_', ' ') + (w.equals(value) ? " (now)" : ""), w.equals(value) ? Material.LIME_DYE : Material.PAPER, p -> save(p, def, w, back));
            if (!def.key().equals("panel.colour")) {
                screen.back(back).open(viewer);
                return;
            }
        }
        screen.button("Type it", Material.NAME_TAG, p -> Screens.type(p, name(def), def.description(), "Text", value, (int) def.max(), "Save", (q, text) -> save(q, def, text, back), back));
        if (words == null) screen.text("Now: " + (value.isEmpty() ? "empty" : value));
        screen.button("Use the default", Material.PAPER, p -> reset(p, def, back)).back(back).open(viewer);
    }

    private void save(Player player, SettingDefinition def, String value, Consumer<Player> then) {
        if (!allowed(player)) return;
        say(player, admin.set(def.key(), value, player.getName()));
        then.accept(player);
    }

    private void reset(Player player, SettingDefinition def, Consumer<Player> then) {
        if (!allowed(player)) return;
        say(player, admin.reset(def.key(), player.getName()));
        then.accept(player);
    }

    private void flip(Player player, String key, Consumer<Player> then) {
        if (!allowed(player)) return;
        say(player, admin.adjust(key, 0, false, player.getName()));
        then.accept(player);
    }

    // ---- one world -----------------------------------------------------------------------------------

    private void openWorld(Player viewer, String id) {
        if (!allowed(viewer)) return;
        WorldsModule.View world = worlds.get().stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
        if (world == null) {
            openRoot(viewer);
            return;
        }
        Dialogs.Screen screen = screen(viewer, world.name());
        for (WorldsModule.RuleView r : world.rules()) {
            boolean on = r.value().equals("on");
            Function<String, String> name = o -> r.labels().getOrDefault(o, capital(o));
            if (r.options().isEmpty()) screen.toggle(r.name(), r.about(), on, p -> inWorld(p, id, r.id(), on ? "off" : "on"));
            else screen.button(r.name() + ": " + name.apply(r.value()), r.about(), Material.REPEATER,
                    p -> choose(p, r.name(), r.about(), r.options(), name, r.value(), (q, o) -> inWorld(q, id, r.id(), o), q -> openWorld(q, id)));
        }
        screen.button("Features in this world", Material.CHEST, p -> openWorldFeatures(p, id)).back(this::openRoot).open(viewer);
    }

    private void openWorldFeatures(Player viewer, String id) {
        if (!allowed(viewer)) return;
        WorldsModule.View world = worlds.get().stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
        if (world == null) {
            openRoot(viewer);
            return;
        }
        Dialogs.Screen screen = screen(viewer, world.name());
        for (WorldsModule.FeatureView f : world.features()) {
            FeatureList.Feature words = FeatureList.of(admin.module(f.id()));
            if (!f.locked()) screen.toggle(words.name(), words.text(), f.on(), p -> {
                change(p, id, f.id(), f.on() ? "off" : "on");
                openWorldFeatures(p, id);
            });
        }
        screen.back(p -> openWorld(p, id)).open(viewer);
    }

    private void inWorld(Player player, String world, String what, String value) {
        change(player, world, what, value);
        openWorld(player, world);
    }

    private void change(Player player, String world, String what, String value) {
        if (!player.hasPermission(PERMISSION)) return; // the screen that follows says so
        if (!player.hasPermission(WorldsModule.ADMIN)) say(player, new ModuleManager.Result(false, "You may not change the settings of a world."));
        else say(player, changeWorld.apply(world, what, value, player.getName()));
    }

    private interface Chosen {
        void accept(Player player, String option);
    }

    private void choose(Player viewer, String title, String about, List<String> options, Function<String, String> name, String now, Chosen then, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        Dialogs.Screen screen = screen(viewer, title);
        if (about != null && !about.isBlank()) screen.text(about);
        for (String o : options) {
            boolean chosen = o.equals(now);
            screen.button(chosen ? name.apply(o) + " (now)" : name.apply(o), chosen ? Material.LIME_DYE : Material.PAPER, p -> then.accept(p, o));
        }
        screen.back(back).open(viewer);
    }

    // ---- Discord -------------------------------------------------------------------------------------

    /** One Discord server as it was read; written again after each change. */
    private static final class Read {
        private final DiscordSettings.Server server;
        private Map<String, String> values = new HashMap<>();

        private Read(DiscordSettings.Server server) {
            this.server = server;
        }
    }

    public void openDiscord(Player viewer) {
        if (!allowed(viewer)) return;
        DiscordSettings now = discord.get();
        List<DiscordSettings.Server> servers = now == null ? null : now.servers();
        if (servers == null || servers.isEmpty()) {
            screen(viewer, "Your Discord").text(now == null ? "This server has no Discord bot yet. The launcher's Discord page helps with that."
                    : servers == null ? "The Discord bot is not connected right now." : "The Discord bot is in no Discord server yet. Invite it first.").back(this::openRoot).open(viewer);
            return;
        }
        if (servers.size() == 1) {
            readServer(viewer, now, servers.get(0), this::openRoot);
            return;
        }
        Dialogs.Screen screen = screen(viewer, "Your Discord");
        for (DiscordSettings.Server s : servers) screen.button(s.name(), Material.NAME_TAG, p -> readServer(p, now, s, this::openDiscord));
        screen.back(this::openRoot).open(viewer);
    }

    private void readServer(Player player, DiscordSettings now, DiscordSettings.Server server, Consumer<Player> back) {
        Dialogs.keep(player);
        background.run(() -> now.values(server.id()), values -> {
            if (!player.isOnline()) return;
            if (values == null) {
                say(player, new ModuleManager.Result(false, "The settings could not be read. Try again."));
                openRoot(player);
                return;
            }
            Read read = new Read(server);
            read.values = values;
            openGroups(player, now, read, back);
        });
    }

    private void openGroups(Player viewer, DiscordSettings now, Read read, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        Dialogs.Screen screen = screen(viewer, read.server.name());
        for (GuildOptions.Group g : now.groups()) {
            boolean running = now.running(g);
            screen.button(running ? g.name() : g.name() + " (off)", running ? g.about() : "Off for the whole Minecraft server.", running ? Material.BOOK : Material.GRAY_DYE,
                    p -> openGroup(p, now, read, g, q -> openGroups(q, now, read, back)));
        }
        screen.back(back).open(viewer);
    }

    private void openGroup(Player viewer, DiscordSettings now, Read read, GuildOptions.Group group, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        Consumer<Player> again = p -> openGroup(p, now, read, group, back);
        Dialogs.Screen screen = screen(viewer, group.name());
        for (GuildOptions.Option o : group.options()) {
            String value = read.values.getOrDefault(o.key(), o.fallback());
            if (o.type() == GuildOptions.Type.SWITCH) {
                screen.toggle(o.name(), o.about(), value.equals("on"), p -> onDiscord(p, now, read, o, value.equals("on") ? "off" : "on", again));
                continue;
            }
            Material icon = switch (o.type()) {
                case NUMBER, CHOICE -> Material.REPEATER;
                case CHANNEL, CATEGORY, CHANNELS -> Material.OAK_SIGN;
                case ROLE, ROLES -> Material.LEATHER_HELMET;
                default -> Material.NAME_TAG;
            };
            screen.button(o.name() + ": " + cut(now.describe(read.server.id(), o, value)), o.about(), icon, p -> openOption(p, now, read, o, value, again));
        }
        screen.columns(1).back(back).open(viewer);
    }

    private void openOption(Player viewer, DiscordSettings now, Read read, GuildOptions.Option o, String value, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        switch (o.type()) {
            case CHOICE -> choose(viewer, o.name(), o.about(), o.choices(), SettingsMenus::capital, value, (p, c) -> onDiscord(p, now, read, o, c, back), back);
            case NUMBER -> about(screen(viewer, o.name()), o).field("value", o.min() + " to " + o.max(), value)
                    .submit("Save", Material.LIME_DYE, (p, typed) -> onDiscord(p, now, read, o, typed.getOrDefault("value", ""), back))
                    .button("Use the default", Material.PAPER, p -> onDiscord(p, now, read, o, "", back)).back(back).open(viewer);
            case CHANNEL, CATEGORY, ROLE -> openOne(viewer, now, read, o, value, 0, back);
            case CHANNELS, ROLES -> openMany(viewer, now, read, o, 0, back);
            default -> {
                if (Screens.fits(value)) Screens.type(viewer, o.name(), o.about().isEmpty() ? null : o.about(), "Text", value, (int) o.max(), "Save", (p, text) -> onDiscord(p, now, read, o, text, back), back,
                        screen -> screen.button("Use the default", Material.PAPER, p -> onDiscord(p, now, read, o, "", back)));
                else openLong(viewer, now, read, o, value, back);
            }
        }
    }

    /** A text that is too long for a field. */
    private void openLong(Player viewer, DiscordSettings now, Read read, GuildOptions.Option o, String value, Consumer<Player> back) {
        about(screen(viewer, o.name()), o).text("Now: " + now.describe(read.server.id(), o, value))
                .button("Type it", Material.NAME_TAG, p -> Screens.type(p, o.name(), null, "Text", value, (int) o.max(), "Save", (q, text) -> onDiscord(q, now, read, o, text, back), back))
                .button("Use the default", Material.PAPER, p -> onDiscord(p, now, read, o, "", back)).back(back).open(viewer);
    }

    private void openOne(Player viewer, DiscordSettings now, Read read, GuildOptions.Option o, String value, int page, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        String server = read.server.id();
        Dialogs.Screen screen = about(screen(viewer, o.name()), o);
        List<DiscordSettings.Choice> all = now.choices(server, o);
        if (all.isEmpty()) screen.text("There is nothing on that Discord server that fits. Check the bot's rights there.");
        Screens.list(screen, all, page, c -> {
            boolean chosen = c.id().equals(value);
            screen.button(now.name(server, c.id()) + (chosen ? " (now)" : ""), chosen ? Material.LIME_DYE : Material.PAPER, p -> onDiscord(p, now, read, o, c.id(), back));
        }, to -> openOne(viewer, now, read, o, value, to, back));
        screen.button("Use the default", Material.PAPER, p -> onDiscord(p, now, read, o, "", back)).back(back).open(viewer);
    }

    private static Dialogs.Screen about(Dialogs.Screen screen, GuildOptions.Option o) {
        return o.about().isEmpty() ? screen : screen.text(o.about());
    }

    /** Several channels or roles: each click adds or removes one. */
    private void openMany(Player viewer, DiscordSettings now, Read read, GuildOptions.Option o, int page, Consumer<Player> back) {
        if (!allowed(viewer)) return;
        Set<String> chosen = new LinkedHashSet<>(Arrays.asList(read.values.getOrDefault(o.key(), "").split(",")));
        chosen.remove("");
        Dialogs.Screen screen = about(screen(viewer, o.name()), o);
        Screens.list(screen, now.choices(read.server.id(), o), page, c -> screen.toggle(c.name(), chosen.contains(c.id()), p -> {
            Set<String> next = new LinkedHashSet<>(chosen);
            if (!next.remove(c.id())) next.add(c.id());
            onDiscord(p, now, read, o, String.join(",", next), q -> openMany(q, now, read, o, page, back));
        }), to -> openMany(viewer, now, read, o, to, back));
        screen.back(back).open(viewer);
    }

    private void onDiscord(Player player, DiscordSettings now, Read read, GuildOptions.Option o, String value, Consumer<Player> then) {
        if (!allowed(player)) return;
        Dialogs.keep(player);
        UUID who = player.getUniqueId();
        String name = player.getName();
        record Outcome(ModuleManager.Result result, Map<String, String> values) { }
        background.run(() -> new Outcome(now.set(read.server.id(), o.key(), value, who, name), now.values(read.server.id())), done -> {
            if (!player.isOnline()) return;
            say(player, done == null ? new ModuleManager.Result(false, "That did not work. See the server log.") : done.result());
            if (done != null && done.values() != null) read.values = done.values();
            then.accept(player);
        });
    }

    // ---- shared --------------------------------------------------------------------------------------

    /** A screen that first says why the last change did not work, if it did not. */
    private Dialogs.Screen screen(Player viewer, String title) {
        Dialogs.Screen screen = Dialogs.screen(title);
        String problem = problems.remove(viewer.getUniqueId());
        return problem == null ? screen : screen.text("§c" + problem);
    }

    private static boolean allowed(Player player) {
        if (player.hasPermission(PERMISSION)) return true;
        MenuManager.close(player);
        Msg.raw(player, "§cYou no longer have permission to change settings.");
        return false;
    }

    /** What worked can be seen on the button. */
    private void say(Player player, ModuleManager.Result result) {
        if (!result.ok()) problems.put(player.getUniqueId(), result.message());
    }
}
