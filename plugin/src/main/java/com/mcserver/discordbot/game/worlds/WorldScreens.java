package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.ItemPicker;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The screens of {@code /worlds}: going to a game mode, and for staff making one of their own and changing what is on
 * in each. Main thread.
 */
final class WorldScreens {

    /** Mobs that look good as a figure, in every version Cubora runs on. */
    private static final List<String> MOBS = List.of("villager", "wandering_trader", "iron_golem", "snow_golem", "allay", "axolotl", "bee", "camel", "cat", "chicken", "cow", "creeper", "enderman", "evoker", "fox", "frog", "goat",
            "horse", "llama", "mooshroom", "panda", "parrot", "pig", "pillager", "polar_bear", "rabbit", "sheep", "skeleton", "sniffer", "spider", "strider", "turtle", "vindicator", "witch", "wither_skeleton", "wolf", "zombie");

    private final WorldsModule worlds;
    private final WorldBook book;
    private final SettingsService settings;

    WorldScreens(WorldsModule worlds, WorldBook book, SettingsService settings) {
        this.worlds = worlds;
        this.book = book;
        this.settings = settings;
    }

    private static boolean staff(Player p) {
        return p.hasPermission(WorldsModule.ADMIN);
    }

    private static Material icon(String name) {
        Material icon = Material.matchMaterial(name);
        return icon == null || !icon.isItem() ? Material.GRASS_BLOCK : icon;
    }

    void open(Player p) {
        Dialogs.Screen screen = Dialogs.screen("Game modes");
        for (WorldBook.Entry e : book.open()) {
            if (worlds.hidden(e)) continue;
            int here = worlds.online(e.id());
            screen.button(here == 0 ? e.name() : e.name() + " (" + here + ")", worlds.about(e), icon(worlds.icon(e)), to -> {
                MenuManager.close(to);
                worlds.go(to, e.id());
            });
        }
        if (staff(p)) {
            screen.button("New game mode", Material.LIME_DYE, this::base);
            screen.button("Change a game mode", Material.ANVIL, this::which);
        }
        screen.open(p);
    }

    // ---- a mode of their own

    private void base(Player p) {
        if (!staff(p)) return;
        Dialogs.Screen screen = Dialogs.screen("New game mode").text("What should it be like? You can change everything later.").columns(2);
        for (WorldKind k : WorldKind.values()) {
            if (k == WorldKind.FACTIONS || k.partOfAnother() || k.single() && book.find(k) != null) continue;
            screen.button(k.label, k.about, icon(k.icon), v -> name(v, k, "", k.about, null));
        }
        screen.back(this::open).open(p);
    }

    private void name(Player p, WorldKind kind, String name, String about, String wrong) {
        Dialogs.Screen screen = Dialogs.screen("New game mode").item(new ItemStack(icon(kind.icon))).text("Like " + kind.label);
        if (wrong != null) screen.text("§c" + wrong);
        String line = about.length() > 64 ? about.substring(0, 64) : about;
        screen.field("name", "Name", name).field("about", "In a few words", line).submit("Next", Material.LIME_DYE, (v, values) -> {
            String called = values.getOrDefault("name", "").strip();
            String said = values.getOrDefault("about", "");
            if (called.isEmpty() || called.length() > 32) name(v, kind, called, said, "The name needs 1 to 32 characters.");
            else ItemPicker.open(v, "Choose its picture", (w, item) -> {
                MenuManager.close(w);
                if (!staff(w)) return;
                Msg.info(w, called + " is being made. This takes a moment.");
                worlds.make(w, kind, called, said, item.name());
            }, w -> name(w, kind, called, said, null));
        }).back(this::base).open(p);
    }

    // ---- changing one

    private void which(Player p) {
        if (!staff(p)) return;
        Dialogs.Screen screen = Dialogs.screen("Change a game mode");
        for (WorldBook.Entry e : book.all()) {
            if (worlds.hidden(e)) continue;
            if (e.removed()) screen.button("Bring back " + e.name(), Material.GRAY_DYE, v -> v.performCommand("worlds restore " + e.id()));
            else screen.button(e.name(), icon(worlds.icon(e)), v -> change(v, e.id()));
        }
        screen.back(this::open).open(p);
    }

    void change(Player p, String id) {
        WorldBook.Entry e = book.get(id);
        if (!staff(p) || e == null || e.removed()) return;
        Dialogs.Screen screen = Dialogs.screen(e.name())
                .button("Name and description", Material.NAME_TAG, v -> words(v, id))
                .button("Picture", icon(worlds.icon(e)), v -> ItemPicker.open(v, "Choose its picture", (w, item) -> {
                    worlds.look(id, "icon", item.name(), w.getName());
                    change(w, id);
                }, w -> change(w, id)))
                .button("Mob in the lobby", Material.ARMOR_STAND, v -> mob(v, id))
                .button("What is on", Material.LEVER, v -> features(v, id))
                .button("Rules", Material.WRITABLE_BOOK, v -> rules(v, id));
        if (worlds.canBeMain(e)) screen.button("Make it the main survival", "Achievements are earned there", Material.NETHER_STAR, v -> {
            v.performCommand("worlds main " + id);
            change(v, id);
        });
        if (book.open().size() > 1) {
            screen.button("Remove", Material.BARRIER, v -> Dialogs.confirm(v, "Remove " + e.name(), "Nobody can go there any more. Its files stay, so you can bring it back.", "Remove",
                    w -> worlds.removeNow(w, id), w -> change(w, id)));
        }
        screen.back(this::which).open(p);
    }

    private void words(Player p, String id) {
        WorldBook.Entry e = book.get(id);
        String about = worlds.about(e);
        Dialogs.screen(e.name()).field("name", "Name", e.name()).field("about", "In a few words", about.length() > 64 ? about.substring(0, 64) : about)
                .submit("Save", Material.LIME_DYE, (v, values) -> {
                    if (!staff(v)) return;
                    String name = values.getOrDefault("name", "");
                    if (!name.isBlank() && !name.equals(e.name())) v.performCommand("worlds rename " + id + " " + name);
                    if (!values.getOrDefault("about", "").equals(about)) worlds.look(id, "about", values.get("about"), v.getName());
                    change(v, id);
                })
                .back(v -> change(v, id)).open(p);
    }

    private void mob(Player p, String id) {
        Dialogs.Screen screen = Dialogs.screen("Mob in the lobby").columns(3);
        for (String mob : MOBS) {
            if (com.mcserver.discordbot.game.hub.HubFigures.look(mob) == null) continue;
            String name = mob.replace('_', ' ');
            Material egg = Material.matchMaterial(mob.toUpperCase(Locale.ROOT) + "_SPAWN_EGG");
            screen.button(Character.toUpperCase(name.charAt(0)) + name.substring(1), egg, v -> {
                if (staff(v)) worlds.look(id, "look", mob, v.getName());
                change(v, id);
            });
        }
        screen.back(v -> change(v, id)).open(p);
    }

    private WorldsModule.View view(String id) {
        return worlds.views().stream().filter(v -> v.id().equals(id)).findFirst().orElse(null);
    }

    private void features(Player p, String id) {
        WorldsModule.View view = view(id);
        if (view == null) return;
        Dialogs.Screen screen = Dialogs.screen(view.name()).columns(2);
        List<WorldsModule.FeatureView> all = new ArrayList<>(view.features());
        all.removeIf(WorldsModule.FeatureView::locked);
        for (WorldsModule.FeatureView f : all) {
            var def = settings.registry().module(f.id());
            screen.toggle(def.displayName(), def.description(), f.on(), v -> {
                if (staff(v)) tell(v, worlds.change(id, f.id(), f.on() ? "off" : "on", v.getName()));
                features(v, id);
            });
        }
        screen.back(v -> change(v, id)).open(p);
    }

    private void rules(Player p, String id) {
        WorldsModule.View view = view(id);
        if (view == null) return;
        Dialogs.Screen screen = Dialogs.screen(view.name()).columns(2);
        for (WorldsModule.RuleView r : view.rules()) {
            if (r.id().equals(WorldRule.TWIST.id())) continue; // /challenge is better at that
            if (r.options().isEmpty()) {
                screen.toggle(r.name(), r.about(), r.value().equals("on"), v -> set(v, id, r.id(), r.value().equals("on") ? "off" : "on"));
                continue;
            }
            screen.button(r.name() + ": " + r.labels().getOrDefault(r.value(), r.value()), r.about(), null, v -> {
                Dialogs.Screen options = Dialogs.screen(r.name());
                for (String o : r.options()) options.button((o.equals(r.value()) ? "§a" : "") + r.labels().getOrDefault(o, o), null, w -> set(w, id, r.id(), o));
                options.back(w -> rules(w, id)).open(v);
            });
        }
        screen.back(v -> change(v, id)).open(p);
    }

    private void set(Player p, String id, String rule, String value) {
        if (staff(p)) tell(p, worlds.change(id, rule, value, p.getName()));
        rules(p, id);
    }

    private static void tell(Player p, com.mcserver.discordbot.settings.ModuleManager.Result r) {
        if (!r.ok()) Msg.err(p, r.message());
    }
}
