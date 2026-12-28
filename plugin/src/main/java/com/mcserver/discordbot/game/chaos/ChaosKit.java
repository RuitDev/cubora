package com.mcserver.discordbot.game.chaos;

import com.mcserver.discordbot.game.arena.KitItems;
import org.bukkit.entity.Player;

import java.util.List;

/** What everybody has in Crystal Chaos. What this version of Minecraft does not know is left out. */
public final class ChaosKit {

    /** The name the way players sort it is kept under. */
    public static final String ID = "chaos";

    private static final String GOOD = " unbreaking:3 mending:1";
    static final List<String> ITEMS = List.of(
            "head netherite_helmet protection:4" + GOOD, "chest netherite_chestplate protection:4" + GOOD, "legs netherite_leggings blast_protection:4" + GOOD, "feet netherite_boots protection:4 feather_falling:4" + GOOD,
            "1 netherite_sword sharpness:5 knockback:1 sweeping:3 sweeping_edge:3" + GOOD, "2 end_crystal*64", "3 obsidian*64", "4 ender_pearl*16", "5 golden_apple*64", "6 respawn_anchor*64", "7 glowstone*64",
            "8 mace density:5 wind_burst:1" + GOOD, "9 wind_charge*64", "off totem_of_undying",
            "+ elytra" + GOOD, "+ firework_rocket*64", "+ netherite_pickaxe efficiency:5" + GOOD, "+ crossbow quick_charge:3 piercing:4" + GOOD, "+ arrow*64", "+ shield" + GOOD,
            "+ end_crystal*64", "+ obsidian*64", "+ ender_pearl*16", "+ ender_pearl*16", "+ ender_pearl*16", "+ experience_bottle*64", "+ splash:strong_strength", "+ splash:strong_swiftness",
            "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying");

    private ChaosKit() { }

    /** Fills an empty inventory. */
    public static void give(Player p) {
        KitItems.give(p, ITEMS);
    }
}
