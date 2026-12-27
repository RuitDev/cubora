package com.mcserver.discordbot.game.setup;

import com.mcserver.discordbot.game.panel.PanelQuestion;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.settings.FeatureList;
import com.mcserver.discordbot.settings.MinecraftSetup;
import com.mcserver.discordbot.settings.ModuleRegistry;
import com.mcserver.discordbot.settings.SettingException;
import com.mcserver.discordbot.settings.SettingsAdmin;
import com.mcserver.discordbot.settings.SetupPresets;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * The {@code /setup} screens: a starting point, what would change, done. Each run owns one {@link MinecraftSetup.Draft}
 * that the screens share; nothing is changed until Apply is clicked. The permission is checked again on every click
 * and all behaviour lives in {@link MinecraftSetup}. Every feature can also be read about: commands, the config.yml
 * values that tune it, the permissions that change it and the data it keeps.
 */
public final class SetupMenus {

    public static final String PERMISSION = "cubora.setup";

    private final MinecraftSetup setup;
    private final PanelQuestion panel;
    /** Reads a key under {@code gameplay.} in config.yml as text, null when absent. Display only. */
    private final Function<String, String> configLookup;

    /** @param panel the question whether players see the panel, which is asked only once */
    public SetupMenus(MinecraftSetup setup, Function<String, String> configLookup, PanelQuestion panel) {
        this.panel = panel;
        this.setup = setup;
        this.configLookup = configLookup;
    }

    /** Starts a fresh wizard run for this player. */
    public void open(Player viewer) {
        MinecraftSetup.Draft draft = setup.newDraft();
        MinecraftSetup.Status status = setup.status();
        Dialogs.Screen screen = Dialogs.screen("Cubora setup")
                .text(status.completed() ? "Last done by " + status.by() + " on " + date(status.at()) + "." : "What should this server have? You can change everything later.");
        List<SetupPresets.Preset> all = new ArrayList<>(setup.presets());
        // Keeping everything is what somebody wants who was here before, not somebody new.
        all.sort(Comparator.comparing(p -> p.keepsCurrent() != status.completed()));
        for (SetupPresets.Preset preset : all) {
            screen.button(preset.name(), preset.description(), presetIcon(preset), p -> {
                if (!allowed(p)) return;
                try {
                    setup.choose(draft, preset.id());
                    review(p, draft);
                } catch (SettingException ex) {
                    Msg.raw(p, "§c" + ex.getMessage());
                }
            });
        }
        screen.open(viewer);
    }

    private static Material presetIcon(SetupPresets.Preset preset) {
        return switch (preset.id()) {
            case "full" -> Material.DIAMOND;
            case "essentials" -> Material.IRON_INGOT;
            case "minimal" -> Material.COPPER_INGOT;
            case "protected" -> Material.GOLDEN_SHOVEL;
            default -> Material.PAPER;
        };
    }

    // ---- what would change ---------------------------------------------------------------------------

    private void review(Player viewer, MinecraftSetup.Draft draft) {
        if (!allowed(viewer)) return;
        List<MinecraftSetup.Line> lines = setup.preview(draft);
        long changes = lines.stream().filter(MinecraftSetup.Line::changes).count();
        Dialogs.Screen screen = Dialogs.screen("Cubora setup").text(changes == 0 ? "Nothing changes." : "Features that change: " + changes);
        List<String> problems = setup.dependencyProblems(draft);
        for (String problem : problems) screen.text("§e" + problem);
        screen.button(changes == 0 ? "Finish" : "Apply", Material.EMERALD_BLOCK, p -> apply(p, draft));
        groups(lines).forEach((name, group) -> screen.button(name + " (" + group.stream().filter(MinecraftSetup.Line::target).count() + " of " + group.size() + " on)", Material.CHEST,
                p -> category(p, draft, name)));
        screen.back(this::open).open(viewer);
    }

    /** The features in the launcher's categories; what can't be changed is left out. */
    private static Map<String, List<MinecraftSetup.Line>> groups(List<MinecraftSetup.Line> lines) {
        Map<String, MinecraftSetup.Line> left = new LinkedHashMap<>();
        for (MinecraftSetup.Line line : lines) if (line.status() != SettingsAdmin.Status.UNAVAILABLE) left.put(line.module().id(), line);
        Map<String, List<MinecraftSetup.Line>> out = new LinkedHashMap<>();
        for (FeatureList.Category c : FeatureList.categories(new ModuleRegistry())) {
            List<MinecraftSetup.Line> in = c.features().stream().map(f -> left.remove(f.id())).filter(Objects::nonNull).toList();
            if (!in.isEmpty()) out.put(c.name(), in);
        }
        if (!left.isEmpty()) out.put("Others", List.copyOf(left.values()));
        return out;
    }

    private void category(Player viewer, MinecraftSetup.Draft draft, String name) {
        if (!allowed(viewer)) return;
        List<MinecraftSetup.Line> lines = groups(setup.preview(draft)).getOrDefault(name, List.of());
        Dialogs.Screen screen = Dialogs.screen(name);
        for (MinecraftSetup.Line line : lines) {
            FeatureList.Feature words = FeatureList.of(line.module());
            screen.toggle(words.name(), words.text() + (line.changes() ? line.current() ? "\nNow on" : "\nNow off" : ""), line.target(), p -> {
                if (!allowed(p)) return;
                try {
                    setup.toggle(draft, line.module().id());
                } catch (SettingException ex) {
                    Msg.raw(p, "§c" + ex.getMessage());
                }
                category(p, draft, name);
            });
        }
        if (lines.stream().anyMatch(l -> ModuleGuide.find(l.module().id()) != null)) screen.button("More about a feature", Material.BOOK, p -> guides(p, draft, name));
        screen.back(p -> review(p, draft)).open(viewer);
    }

    // ---- one feature in detail -----------------------------------------------------------------------

    private void guides(Player viewer, MinecraftSetup.Draft draft, String name) {
        Dialogs.Screen screen = Dialogs.screen("About which feature?");
        for (MinecraftSetup.Line line : groups(setup.preview(draft)).getOrDefault(name, List.of())) {
            ModuleGuide.Guide guide = ModuleGuide.find(line.module().id());
            if (guide != null) screen.button(FeatureList.of(line.module()).name(), Material.PAPER, p -> guide(p, draft, name, line, guide));
        }
        screen.back(p -> category(p, draft, name)).open(viewer);
    }

    private void guide(Player viewer, MinecraftSetup.Draft draft, String category, MinecraftSetup.Line line, ModuleGuide.Guide guide) {
        Dialogs.Screen screen = Dialogs.screen(FeatureList.of(line.module()).name()).text(line.module().description());
        if (guide.note() != null) screen.text(guide.note());
        if (!guide.commands().isEmpty()) screen.text("§fCommands").text(String.join("  ", guide.commands()));
        if (!guide.configKeys().isEmpty()) {
            screen.text("§fIn config.yml, under gameplay:");
            for (String key : guide.configKeys()) {
                String value = configLookup.apply(key);
                screen.text(key + ": " + (value == null ? "default" : value));
            }
        }
        if (!guide.permissions().isEmpty() || !guide.patterns().isEmpty()) {
            screen.text("§fPermissions");
            guide.permissions().forEach(screen::text);
            guide.patterns().forEach(screen::text);
        }
        if (!guide.data().isEmpty()) {
            screen.text("§fKept when it is switched off");
            for (ModuleGuide.Data d : guide.data()) screen.text(d.what());
        }
        screen.back(p -> guides(p, draft, category)).open(viewer);
    }

    // ---- apply and done ------------------------------------------------------------------------------

    private void apply(Player player, MinecraftSetup.Draft draft) {
        if (allowed(player)) done(player, setup.apply(draft, player.getName()));
    }

    /** Without a way back: the review is out of date now. */
    private void done(Player viewer, MinecraftSetup.Outcome outcome) {
        Dialogs.Screen screen = Dialogs.screen(outcome.completed() ? "Setup is done" : "Setup is not complete");
        screen.text("Features changed: " + outcome.changed().size());
        for (String line : outcome.failed()) screen.text("§c" + line);
        if (outcome.warning() != null) screen.text("§e" + outcome.warning());
        // Once, unless somebody was asked already.
        if (panel.open()) {
            screen.text("Show players a panel at the right side, with their name, world and more?")
                    .button("Yes, show it", Material.LIME_DYE, p -> choosePanel(p, outcome, "on"))
                    .button("No, thanks", Material.GRAY_DYE, p -> choosePanel(p, outcome, "off"));
        }
        screen.closeLabel("Done").open(viewer);
    }

    private void choosePanel(Player player, MinecraftSetup.Outcome outcome, String value) {
        if (!allowed(player)) return;
        panel.done();
        player.performCommand("settings set panel.enabled " + value);
        done(player, outcome);
    }

    // ---- shared --------------------------------------------------------------------------------------

    private static boolean allowed(Player player) {
        if (player.hasPermission(PERMISSION)) return true;
        MenuManager.close(player);
        Msg.raw(player, "§cYou no longer have permission to run setup.");
        return false;
    }

    private static String date(long epochMillis) {
        return epochMillis <= 0 ? "an unknown date" : Instant.ofEpochMilli(epochMillis).toString().substring(0, 10);
    }
}
