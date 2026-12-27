package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

/** The kits of a duel from {@code /duels}. */
enum DuelKit {
    CLASSIC("Classic", Material.IRON_SWORD, "Iron armour, sword, rod, bow and a golden apple."),
    SWORD("Sword", Material.DIAMOND_SWORD, "Diamond armour and a diamond sword. Nothing else."),
    ARCHER("Archer", Material.BOW, "Leather armour, a bow with 32 arrows and a stone sword."),
    GAPPLE("Golden apple", Material.GOLDEN_APPLE, "Diamond armour, a sharp sword and 8 golden apples.");

    final String label;
    final Material icon;
    final String about;

    DuelKit(String label, Material icon, String about) {
        this.label = label;
        this.icon = icon;
        this.about = about;
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Fills an empty inventory. */
    void give(Player p) {
        String armour = this == ARCHER ? "LEATHER" : this == CLASSIC ? "IRON" : "DIAMOND";
        p.getInventory().setItem(EquipmentSlot.HEAD, new ItemStack(Material.valueOf(armour + "_HELMET")));
        p.getInventory().setItem(EquipmentSlot.CHEST, new ItemStack(Material.valueOf(armour + "_CHESTPLATE")));
        p.getInventory().setItem(EquipmentSlot.LEGS, new ItemStack(Material.valueOf(armour + "_LEGGINGS")));
        p.getInventory().setItem(EquipmentSlot.FEET, new ItemStack(Material.valueOf(armour + "_BOOTS")));
        switch (this) {
            case CLASSIC -> p.getInventory().addItem(new ItemStack(Material.IRON_SWORD), new ItemStack(Material.FISHING_ROD), new ItemStack(Material.BOW),
                    new ItemStack(Material.GOLDEN_APPLE), new ItemStack(Material.ARROW, 8));
            case SWORD -> p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD));
            case ARCHER -> p.getInventory().addItem(new ItemStack(Material.STONE_SWORD), new ItemStack(Material.BOW), new ItemStack(Material.ARROW, 32));
            case GAPPLE -> {
                ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
                Enchantment sharpness = Enchantment.getByKey(NamespacedKey.minecraft("sharpness"));
                if (sharpness != null) sword.addEnchantment(sharpness, 2);
                p.getInventory().addItem(sword, new ItemStack(Material.GOLDEN_APPLE, 8));
            }
        }
    }
}
