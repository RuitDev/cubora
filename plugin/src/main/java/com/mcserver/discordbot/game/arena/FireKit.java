package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

/** The kits of a fireball duel. Fire charges come back over time, up to {@code charges}. */
enum FireKit {
    FIREBALL("Fireballs", Material.FIRE_CHARGE, "Many fireballs and a stone sword.", 8, 0),
    JUMPER("TNT jumper", Material.TNT, "TNT to leap with, and a few fireballs.", 4, 8),
    BATTER("Knockback stick", Material.STICK, "A stick that sends them flying, and a few fireballs.", 4, 0);

    final String label;
    final Material icon;
    final String about;
    final int charges;
    private final int tnt;

    FireKit(String label, Material icon, String about, int charges, int tnt) {
        this.label = label;
        this.icon = icon;
        this.about = about;
        this.charges = charges;
        this.tnt = tnt;
    }

    String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Adds the weapons; blocks and armour come from the bridge. */
    void give(Player p) {
        if (this == BATTER) {
            ItemStack stick = new ItemStack(Material.STICK);
            Enchantment knockback = Enchantment.getByKey(NamespacedKey.minecraft("knockback"));
            if (knockback != null) stick.addUnsafeEnchantment(knockback, 2);
            p.getInventory().addItem(stick);
        } else {
            p.getInventory().addItem(new ItemStack(Material.STONE_SWORD));
        }
        p.getInventory().addItem(new ItemStack(Material.FIRE_CHARGE, charges));
        if (tnt > 0) p.getInventory().addItem(new ItemStack(Material.TNT, tnt));
    }
}
