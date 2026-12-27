package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a screen of {@code /duels} shows, without how it is drawn, which {@link DuelDraw} does. A choice is the words
 * after {@code /duels}, so every screen does what typing does. {@code back} is null on the first screen.
 */
record DuelScreen(String title, List<String> text, int columns, List<Option> options, String back) {

    /** @param face the player whose face the button has, or null */
    record Option(Material icon, String name, String about, String command, String face) { }

    private static Option option(Material icon, String name, String about, String command) {
        return new Option(icon, name, about, command, null);
    }

    /**
     * Every way to duel.
     *
     * @param waits  how many wait for an opponent, by the id of what they picked
     * @param mine   what the player waits for, or null
     * @param target whom to challenge with the choice, or null
     */
    static DuelScreen main(boolean duel, boolean bridge, boolean practice, boolean fireball, Map<String, Integer> waits, String mine, String target) {
        List<Option> out = new ArrayList<>();
        String to = target == null ? "" : " " + target;
        if (mine != null) out.add(option(Material.BARRIER, "Stop waiting", "You wait for an opponent: " + mine, "leave"));
        if (duel) for (DuelKit k : DuelKit.values()) out.add(kind(k.icon, k.label, k.about, k.id(), to, waits));
        if (bridge) out.add(kind(Material.RED_WOOL, "Bridge", "Build across and stand on their colour.", Duels.BRIDGE, to, waits));
        if (fireball) out.add(kind(Material.FIRE_CHARGE, "Fireball", "Blast them off their island.", FireKit.FIREBALL.id(), to, waits));
        if (practice && target == null) out.add(option(Material.OAK_PLANKS, "Bridge practice", "Alone against the clock.", "practice"));
        return new DuelScreen(target == null ? "Duels" : "Duel against " + target, List.of(), 2, out, null);
    }

    private static Option kind(Material icon, String name, String about, String id, String to, Map<String, Integer> waits) {
        int n = waits.getOrDefault(id, 0);
        return option(icon, n == 0 ? name : name + " (" + n + " waiting)", about, "pick " + id + to);
    }

    /**
     * Whom to fight.
     *
     * @param id     what was picked
     * @param old    1.8 fighting
     * @param ask    the player chooses between 1.8 and modern fighting here
     * @param fire   the kit of a fireball duel, or null
     * @param target the one player who can be picked, or null for everyone in {@code players}
     */
    static DuelScreen opponents(String id, String label, boolean old, boolean ask, FireKit fire, int waiting, List<String> players, String target) {
        List<Option> out = new ArrayList<>();
        String to = target == null ? "" : " " + target;
        String style = old ? "old" : "modern";
        if (ask) out.add(option(old ? Material.WOODEN_SWORD : Material.SHIELD, "Combat: " + (old ? "1.8" : "modern"),
                old ? "No cooldown between hits. Click for modern combat." : "With cooldown and shields. Click for 1.8 combat.", "pick " + id + " " + (old ? "modern" : "old") + to));
        if (fire != null) {
            FireKit next = FireKit.values()[(fire.ordinal() + 1) % FireKit.values().length];
            out.add(option(fire.icon, "Kit: " + fire.label, fire.about + " Click for the next kit.", "pick " + next.id() + " old" + to));
        }
        if (target == null) out.add(option(Material.CLOCK, waiting > 0 ? "Anyone (" + waiting + " waiting)" : "Anyone", waiting > 0 ? "Starts at once." : "Starts when somebody picks the same.", "queue " + id + " " + style));
        for (String name : target == null ? players : List.of(target)) {
            out.add(new Option(Material.PLAYER_HEAD, target == null ? name : "Challenge " + name, "Sends a challenge.", "challenge " + id + " " + style + " " + name, name));
        }
        return new DuelScreen(label, target == null ? List.of("Whom do you want to fight?") : List.of(), target == null && players.size() > 4 ? 2 : 1, out, "menu" + to);
    }
}
