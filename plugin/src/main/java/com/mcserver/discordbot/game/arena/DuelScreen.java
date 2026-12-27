package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * What a screen of {@code /duels} shows, without how it is drawn, which {@link DuelDraw} does. A choice is the words
 * after {@code /duels}, so every screen does what typing does. {@code back} is null on the first screen.
 */
record DuelScreen(String title, List<Option> options, String back) {

    record Option(Material icon, String name, List<String> about, String command) { }

    private static Option option(Material icon, String name, String command, String... about) {
        return new Option(icon, name, List.of(about), command);
    }

    static DuelScreen main(boolean duel, boolean bridge, boolean practice, boolean fireball) {
        List<Option> out = new ArrayList<>();
        if (duel) out.add(option(Material.IRON_SWORD, "§b1v1 duel", "pick duel", "§7Choose a kit and how to fight"));
        if (bridge) out.add(option(Material.RED_WOOL, "§cBridge duel", "pick bridge", "§7Build across and reach their goal"));
        if (practice) out.add(option(Material.OAK_PLANKS, "§aBridge practice", "practice", "§7Practise bridging on your own"));
        if (fireball) out.add(option(Material.FIRE_CHARGE, "§6Fireball duel", "pick fireball", "§7Blast them off their island"));
        return new DuelScreen("Duels", out, null);
    }

    static DuelScreen kits() {
        List<Option> out = new ArrayList<>();
        for (DuelKit k : DuelKit.values()) out.add(option(k.icon, "§b" + k.label, "pick duel " + k.id(), "§7" + k.about));
        return new DuelScreen("Choose a kit", out, "");
    }

    static DuelScreen fireKits() {
        List<Option> out = new ArrayList<>();
        for (FireKit k : FireKit.values()) out.add(option(k.icon, "§6" + k.label, "pick fireball " + k.id(), "§7" + k.about));
        return new DuelScreen("Choose a kit", out, "");
    }

    /** The screen before: the kits after a kit was chosen, else the first one. */
    private static String before(String so) {
        int space = so.lastIndexOf(' ');
        return space < 0 ? "" : "pick " + so.substring(0, space);
    }

    /** {@code so} is what was chosen so far, such as {@code duel sword}. */
    static DuelScreen styles(String so) {
        return new DuelScreen("How to fight", List.of(
                option(Material.DIAMOND_SWORD, "§e1.8 combat", "pick " + so + " old", "§7No cooldown, old knockback, sword blocking"),
                option(Material.SHIELD, "§aModern combat", "pick " + so + " modern", "§7Cooldown, sweeping and shields as today")), before(so));
    }

    static DuelScreen opponents(String so, List<String> players) {
        List<Option> out = new ArrayList<>();
        out.add(option(Material.CLOCK, "§aAnyone", "queue " + so, "§7Wait for whoever picks the same"));
        for (String name : players) out.add(option(Material.PLAYER_HEAD, "§f" + name, "challenge " + so + " " + name, "§7Send a challenge"));
        return new DuelScreen("Against whom?", out, "pick " + so.substring(0, so.lastIndexOf(' ')));
    }
}
