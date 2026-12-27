package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;

/**
 * What a screen of {@code /duels} shows, without how it is drawn: {@link DuelDraw} makes a chest of it, and something
 * else could make a dialog of it. A choice is the words after {@code /duels}, so every screen does what typing does.
 */
record DuelScreen(String title, List<Option> options) {

    record Option(Material icon, String name, List<String> about, String command) { }

    private static Option option(Material icon, String name, String command, String... about) {
        return new Option(icon, name, List.of(about), command);
    }

    static DuelScreen main(boolean duel, boolean bridge, boolean practice) {
        List<Option> out = new ArrayList<>();
        if (duel) out.add(option(Material.IRON_SWORD, "§b1v1 duel", "pick duel", "§7Choose a kit and how to fight"));
        if (bridge) out.add(option(Material.RED_WOOL, "§cBridge duel", "pick bridge", "§7Build across and reach their goal"));
        if (practice) out.add(option(Material.OAK_PLANKS, "§aBridge practice", "practice", "§7Practise bridging on your own"));
        return new DuelScreen("Duels", out);
    }

    static DuelScreen kits() {
        List<Option> out = new ArrayList<>();
        for (DuelKit k : DuelKit.values()) out.add(option(k.icon, "§b" + k.label, "pick duel " + k.id(), "§7" + k.about));
        return new DuelScreen("Choose a kit", out);
    }

    /** {@code so} is what was chosen so far, such as {@code duel sword}. */
    static DuelScreen styles(String so) {
        return new DuelScreen("How to fight", List.of(
                option(Material.DIAMOND_SWORD, "§e1.8 combat", "pick " + so + " old", "§7No cooldown, old knockback, sword blocking"),
                option(Material.SHIELD, "§aModern combat", "pick " + so + " modern", "§7Cooldown, sweeping and shields as today")));
    }

    static DuelScreen opponents(String so, List<String> players) {
        List<Option> out = new ArrayList<>();
        out.add(option(Material.CLOCK, "§aAnyone", "queue " + so, "§7Wait for whoever picks the same"));
        for (String name : players) out.add(option(Material.PLAYER_HEAD, "§f" + name, "challenge " + so + " " + name, "§7Send a challenge"));
        return new DuelScreen("Against whom?", out);
    }
}
