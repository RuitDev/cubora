package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The kits of a duel from {@code /duels}. An item is one line: where it goes (a hotbar slot from 1, {@code +} for
 * anywhere, or a piece of armour), what it is, {@code *} how many, and its enchantments. A line that starts with
 * {@code 1.8} or {@code new} is only for that way of fighting.
 */
enum DuelKit {
    SWORD("Sword", Material.DIAMOND_SWORD, "Diamond armour and a sharp sword. Nothing else.", Style.ASK, Ground.FIELD, 300, true,
            armour("diamond", 3, 4, 4, 4, "unbreaking:3"),
            List.of("1 diamond_sword sharpness:5 unbreaking:3")),
    AXE("Axe and shield", Material.DIAMOND_AXE, "The axe breaks a raised shield, the sword punishes. With bow and crossbow.", Style.MODERN, Ground.FIELD, 300, true,
            armour("diamond", 0, 0, 0, 0, ""),
            List.of("1 diamond_axe", "2 diamond_sword", "3 crossbow", "4 bow", "9 arrow*6", "off shield")),
    UHC("UHC", Material.LAVA_BUCKET, "Health only comes back from golden apples. Build, trap, use lava and water.", Style.MODERN, Ground.LAND, 600, false,
            armour("diamond", 2, 2, 2, 2, ""),
            List.of("1 diamond_sword sharpness:1", "2 diamond_axe sharpness:1", "3 bow power:1", "4 golden_apple*10", "5 water_bucket", "6 lava_bucket", "7 cobblestone*64",
                    "8 cobweb*8", "9 crossbow piercing:1", "+ arrow*16", "+ diamond_pickaxe efficiency:3", "+ water_bucket", "+ lava_bucket", "+ oak_planks*64", "+ cobblestone*64", "off shield")),
    CRYSTAL("Crystal", Material.END_CRYSTAL, "End crystals on obsidian, respawn anchors and totems in netherite armour.", Style.MODERN, Ground.LAND, 600, true,
            List.of("head netherite_helmet protection:4 unbreaking:3 mending:1", "chest netherite_chestplate protection:4 unbreaking:3 mending:1",
                    "legs netherite_leggings blast_protection:4 unbreaking:3 mending:1", "feet netherite_boots protection:4 feather_falling:4 unbreaking:3 mending:1"),
            List.of("1 netherite_sword sharpness:5 knockback:1 sweeping:3 sweeping_edge:3 unbreaking:3 mending:1", "2 end_crystal*64", "3 obsidian*64", "4 ender_pearl*16", "5 golden_apple*64",
                    "6 respawn_anchor*64", "7 glowstone*64", "8 netherite_pickaxe efficiency:5 unbreaking:3 mending:1", "9 totem_of_undying", "off totem_of_undying",
                    "+ end_crystal*64", "+ obsidian*64", "+ ender_pearl*16", "+ ender_pearl*16", "+ experience_bottle*64", "+ experience_bottle*64",
                    "+ splash:strong_strength", "+ splash:strong_strength", "+ splash:strong_swiftness", "+ splash:strong_swiftness",
                    "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying", "+ totem_of_undying")),
    POTION("Potion", Material.SPLASH_POTION, "An inventory full of splash potions of healing. Throw them at your feet.", Style.ASK, Ground.FIELD, 600, true,
            armour("diamond", 4, 4, 4, 4, "unbreaking:3"),
            List.of("1.8 1 diamond_sword sharpness:3 fire_aspect:2 unbreaking:3", "new 1 diamond_sword sharpness:5 unbreaking:3", "1.8 2 ender_pearl*16", "new 2 splash:strong_strength",
                    "8 splash:strong_swiftness", "9 cooked_beef*16", "1.8 + potion:long_fire_resistance", "+ splash:strong_swiftness", "+ splash:strong_swiftness",
                    "new + splash:strong_strength", "new + splash:strong_strength", "* splash:strong_healing")),
    BOW("Bow", Material.BOW, "Only a bow, with arrows that never run out. Use the cover.", Style.ASK, Ground.COVER, 300, true,
            armour("leather", 2, 2, 2, 2, "unbreaking:3"),
            List.of("1 bow power:1 infinity:1 unbreaking:3", "9 arrow")),
    GAPPLE("Golden apple", Material.GOLDEN_APPLE, "Strong armour, a strong sword and eight golden apples.", Style.ASK, Ground.FIELD, 600, true,
            armour("diamond", 4, 4, 4, 4, "unbreaking:3"),
            List.of("1 diamond_sword sharpness:5 unbreaking:3", "2 golden_apple*8")),
    CLASSIC("Classic", Material.FISHING_ROD, "Iron armour, sword, fishing rod, bow and one golden apple.", Style.ASK, Ground.FIELD, 300, true,
            armour("iron", 0, 0, 0, 0, ""),
            List.of("1 iron_sword", "2 fishing_rod", "3 bow", "4 golden_apple", "9 arrow*8")),
    SUMO("Sumo", Material.SLIME_BALL, "Push the other one off. Hits do no damage.", Style.OLD, Ground.RING, 180, true, List.of(), List.of());

    /** How a kit is fought with: like 1.8, like today, or the player chooses. */
    enum Style { OLD, MODERN, ASK }

    /** Where it is played. Players build and dig on LAND only. */
    enum Ground { FIELD, COVER, LAND, RING }

    /** @param old null for both ways of fighting */
    record Item(Boolean old, String slot, String item, int count, Map<String, Integer> enchantments) {
        static Item parse(String line) {
            Boolean old = line.startsWith("1.8 ") ? Boolean.TRUE : line.startsWith("new ") ? Boolean.FALSE : null;
            String[] words = (old == null ? line : line.substring(4)).trim().split(" +");
            String[] what = words[1].split("\\*");
            Map<String, Integer> with = new java.util.LinkedHashMap<>();
            for (int i = 2; i < words.length; i++) with.put(words[i].split(":")[0], Integer.parseInt(words[i].split(":")[1]));
            return new Item(old, words[0], what[0], what.length > 1 ? Integer.parseInt(what[1]) : 1, with);
        }
    }

    final String label;
    final Material icon;
    final String about;
    final Style style;
    final Ground ground;
    final int seconds;
    /** Health comes back by itself. */
    final boolean heals;
    private final List<Item> items = new ArrayList<>();

    DuelKit(String label, Material icon, String about, Style style, Ground ground, int seconds, boolean heals, List<String> armour, List<String> items) {
        this.label = label;
        this.icon = icon;
        this.about = about;
        this.style = style;
        this.ground = ground;
        this.seconds = seconds;
        this.heals = heals;
        armour.forEach(l -> this.items.add(Item.parse(l)));
        items.forEach(l -> this.items.add(Item.parse(l)));
    }

    private static List<String> armour(String of, int head, int chest, int legs, int feet, String also) {
        List<String> out = new ArrayList<>();
        String[] pieces = {"head " + of + "_helmet", "chest " + of + "_chestplate", "legs " + of + "_leggings", "feet " + of + "_boots"};
        int[] protection = {head, chest, legs, feet};
        for (int i = 0; i < 4; i++) out.add((pieces[i] + (protection[i] > 0 ? " protection:" + protection[i] : "") + " " + also).trim());
        return out;
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    static DuelKit find(String id) {
        for (DuelKit k : values()) if (k.id().equalsIgnoreCase(id)) return k;
        return null;
    }

    /** Whether players start with this block. */
    boolean brings(Material block) {
        return items.stream().anyMatch(i -> i.item().equalsIgnoreCase(block.name()));
    }

    boolean builds() {
        return ground == Ground.LAND;
    }

    List<Item> items(boolean old) {
        return items.stream().filter(i -> i.old() == null || i.old() == old).toList();
    }

    /** Fills an empty inventory. */
    void give(Player p, boolean old) {
        var inv = p.getInventory();
        for (Item i : items(old)) {
            ItemStack stack = DuelItems.make(i);
            switch (i.slot()) {
                case "head" -> inv.setItem(EquipmentSlot.HEAD, stack);
                case "chest" -> inv.setItem(EquipmentSlot.CHEST, stack);
                case "legs" -> inv.setItem(EquipmentSlot.LEGS, stack);
                case "feet" -> inv.setItem(EquipmentSlot.FEET, stack);
                case "off" -> inv.setItem(EquipmentSlot.OFF_HAND, stack);
                case "+" -> {
                    // Behind the hotbar first, so that it stays as it is meant.
                    int free = 9;
                    while (free < 36 && inv.getItem(free) != null) free++;
                    if (free < 36) inv.setItem(free, stack);
                    else inv.addItem(stack);
                }
                case "*" -> {
                    for (int s = 0; s < 36; s++) if (inv.getItem(s) == null) inv.setItem(s, stack.clone());
                }
                default -> inv.setItem(Integer.parseInt(i.slot()) - 1, stack);
            }
        }
        inv.setHeldItemSlot(0);
    }
}
