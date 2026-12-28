package com.mcserver.discordbot.game.loadout;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What players can put into a kit of their own, written as in the ready-made kits. */
enum Palette {
    WEAPONS("Weapons", Material.DIAMOND_SWORD, "netherite_sword sharpness:5 unbreaking:3", "diamond_sword sharpness:5 unbreaking:3", "diamond_sword", "iron_sword", "stone_sword",
            "netherite_axe sharpness:5 unbreaking:3", "diamond_axe", "iron_axe", "mace density:5 wind_burst:1 unbreaking:3", "trident loyalty:3 impaling:5", "bow power:4 unbreaking:3", "bow", "bow infinity:1 power:1",
            "crossbow quick_charge:3 piercing:4", "crossbow", "arrow", "spectral_arrow", "shield", "fishing_rod", "stick knockback:2", "snowball", "egg", "fire_charge"),
    ARMOUR("Armour", Material.DIAMOND_CHESTPLATE, "netherite_helmet protection:4 unbreaking:3", "netherite_chestplate protection:4 unbreaking:3", "netherite_leggings blast_protection:4 unbreaking:3",
            "netherite_boots protection:4 feather_falling:4 unbreaking:3", "diamond_helmet protection:4 unbreaking:3", "diamond_chestplate protection:4 unbreaking:3", "diamond_leggings protection:4 unbreaking:3",
            "diamond_boots protection:4 unbreaking:3", "diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots", "iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots",
            "leather_helmet protection:2", "leather_chestplate protection:2", "leather_leggings protection:2", "leather_boots protection:2", "elytra unbreaking:3", "turtle_helmet"),
    BLOCKS("Blocks", Material.OBSIDIAN, "end_crystal", "obsidian", "respawn_anchor", "glowstone", "cobblestone", "oak_planks", "white_wool", "cobweb", "tnt", "flint_and_steel", "water_bucket", "lava_bucket",
            "slime_block", "ladder", "oak_boat", "powder_snow_bucket"),
    FOOD("Food and potions", Material.GOLDEN_APPLE, "golden_apple", "enchanted_golden_apple", "cooked_beef", "totem_of_undying", "splash:strong_healing", "splash:strong_strength", "splash:strong_swiftness",
            "splash:long_slowness", "splash:strong_poison", "potion:long_fire_resistance", "potion:strong_strength", "potion:strong_swiftness", "potion:strong_leaping", "experience_bottle", "milk_bucket"),
    TOOLS("Tools", Material.ENDER_PEARL, "ender_pearl", "wind_charge", "firework_rocket", "netherite_pickaxe efficiency:5 unbreaking:3", "diamond_pickaxe efficiency:3", "diamond_shovel efficiency:3",
            "diamond_axe efficiency:3", "shears", "chorus_fruit");

    final String label;
    final Material icon;
    final List<String> lines;

    Palette(String label, Material icon, String... lines) {
        this.label = label;
        this.icon = icon;
        this.lines = List.of(lines);
    }

    /** The ones this version of Minecraft has. */
    List<String> known() {
        List<String> out = new ArrayList<>();
        for (String l : lines) if (Loadouts.item(l) != null) out.add(l);
        return out;
    }

    static boolean has(String line) {
        for (Palette p : values()) if (p.lines.contains(line)) return true;
        return false;
    }

    /** How a stack is written in a kit: how many, then what. */
    static String write(String line, int count) {
        return count + " " + line;
    }

    /** Null for anything that is not in the palette. */
    static ItemStack read(String text) {
        int space = text.indexOf(' ');
        if (space < 1 || !text.substring(0, space).matches("[1-9][0-9]?")) return null;
        String line = text.substring(space + 1);
        ItemStack item = has(line) ? Loadouts.item(line) : null;
        if (item != null) item.setAmount(Math.min(Integer.parseInt(text.substring(0, space)), item.getMaxStackSize()));
        return item;
    }

    /** @param place 0 the head to 3 the feet */
    static boolean fits(ItemStack item, int place) {
        String n = item.getType().name().toLowerCase(Locale.ROOT);
        return switch (place) {
            case 0 -> n.endsWith("_helmet");
            case 1 -> n.endsWith("_chestplate") || n.equals("elytra");
            case 2 -> n.endsWith("_leggings");
            default -> n.endsWith("_boots");
        };
    }
}
