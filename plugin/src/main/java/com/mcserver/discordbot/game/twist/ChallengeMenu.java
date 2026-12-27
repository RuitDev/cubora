package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** The screens of {@code /challenge}: groups of challenges to combine, and Start. Every click is checked again. */
final class ChallengeMenu {

    private final TwistsModule module;
    private final WorldsModule worlds;

    ChallengeMenu(TwistsModule module, WorldsModule worlds) {
        this.module = module;
        this.worlds = worlds;
    }

    /** Where they stand, or else the only world it could be about. */
    void open(Player p) {
        List<String> all = module.open(p);
        String here = worlds.at(p);
        List<String> made = all.stream().filter(worlds::chaos).toList();
        if (made.contains(here) || all.contains(here) && !Twists.OFF.equals(worlds.choice(here))) main(p, here, null);
        else if (made.size() == 1) main(p, made.get(0), null);
        else if (made.isEmpty() && all.contains(here)) main(p, here, null);
        else if (all.size() == 1) main(p, all.get(0), null);
        else where(p);
    }

    private void where(Player p) {
        List<String> all = module.open(p);
        Dialogs.Screen screen = Dialogs.screen("Challenges");
        if (all.isEmpty()) {
            screen.text("There is no world for challenges yet.");
            if (p.hasPermission(WorldsModule.ADMIN)) screen.button("Make one", Material.LIME_DYE, v -> v.performCommand("worlds create fun"));
        } else screen.text("In which world?");
        for (String id : all) {
            screen.button(module.nameOf(id), Twists.label(worlds.choice(id)), worlds.chaos(id) ? Material.SLIME_BLOCK : Material.GRASS_BLOCK, v -> main(v, id, null));
        }
        screen.open(p);
    }

    private void main(Player p, String world, String wrong) {
        if (!worlds.ids().contains(world)) {
            where(p);
            return;
        }
        String now = worlds.choice(world);
        boolean on = module.on(world);
        boolean may = module.mayPick(p, world);
        Dialogs.Screen screen = Dialogs.screen("Challenges");
        screen.text(on ? "§aRunning: §f" + Twists.label(now) : now.equals(Twists.OFF) ? "Pick one, or two to combine them." : "Chosen: §f" + Twists.label(now));
        if (!may) screen.text("Only staff can change the challenge here.");
        if (wrong != null) screen.text("§c" + wrong);
        if (on && module.mayStart(p)) {
            screen.button("Stop", Material.RED_DYE, v -> {
                module.stop(v, world);
                main(v, world, null);
            });
        } else if (!now.equals(Twists.OFF) && module.mayStart(p)) {
            screen.button("§aStart", Material.LIME_DYE, v -> {
                String no = module.start(v, world);
                if (no != null) main(v, world, no);
            });
        }
        if (may) {
            boolean random = now.equals(Twists.RANDOM);
            screen.button((random ? "§a" : "") + "Surprise me", "A new challenge from time to time", Material.ENDER_EYE, v -> {
                String no = module.change(v, world, random ? Twists.OFF : Twists.RANDOM);
                main(v, world, no);
            });
            for (Twists.Group g : Twists.GROUPS) {
                List<String> chosen = Twists.picked(now).stream().filter(g.ids()::contains).toList();
                screen.button(chosen.isEmpty() ? g.name() : "§a" + Twists.label(String.join(",", chosen)), Material.valueOf(g.icon()), v -> group(v, world, g, null));
            }
        }
        if (module.open(p).size() > 1 && !world.equals(worlds.at(p))) screen.button("World: " + module.nameOf(world), Material.COMPASS, this::where);
        if (!world.equals(worlds.at(p))) screen.button("Go there", Material.ENDER_PEARL, v -> worlds.go(v, world));
        screen.open(p);
    }

    private void group(Player p, String world, Twists.Group g, String wrong) {
        List<String> picked = Twists.picked(worlds.choice(world));
        Dialogs.Screen screen = Dialogs.screen(g.name()).columns(2);
        if (wrong != null) screen.text("§c" + wrong);
        for (Twist.Info t : Twists.here()) {
            if (!g.ids().contains(t.id()) || t.id().equals(Twists.VOICES) && !p.hasPermission(TwistsModule.ADMIN)) continue;
            boolean chosen = picked.contains(t.id());
            List<String> about = new ArrayList<>(List.of(Msg.tr(p, t.about())));
            if (t.players() > 1) about.add(Msg.tr(p, "Takes " + t.players() + " players."));
            Material icon = Material.matchMaterial(t.icon());
            screen.button((chosen ? "§a✔ " : "") + Msg.tr(p, t.name()), String.join("\n", about), icon == null || !icon.isItem() ? Material.PAPER : icon, v -> {
                if (!worlds.ids().contains(world)) return;
                String no = module.change(v, world, Twists.pick(worlds.choice(world), t.id()));
                if (no != null) group(v, world, g, no);
                else main(v, world, null);
            });
        }
        screen.back(v -> main(v, world, null)).open(p);
    }
}
