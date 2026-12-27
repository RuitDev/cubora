package com.mcserver.discordbot.game.arena;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;

/** Makes the items of the duel kits. */
final class DuelItems {

    private DuelItems() { }

    static ItemStack make(DuelKit.Item i) {
        ItemStack stack;
        int colon = i.item().indexOf(':');
        if (colon > 0) stack = potion(i.item().substring(0, colon).equals("splash") ? "splash_potion" : "potion", i.item().substring(colon + 1));
        else stack = new ItemStack(Material.valueOf(i.item().toUpperCase(java.util.Locale.ROOT)));
        stack.setAmount(i.count());
        i.enchantments().forEach((name, level) -> {
            // Some have another name in newer versions; the kit lists both.
            Enchantment e = Enchantment.getByKey(NamespacedKey.minecraft(name));
            if (e != null) stack.addUnsafeEnchantment(e, level);
        });
        return stack;
    }

    /** Written as in {@code /give}, because the methods for it differ from version to version. */
    private static ItemStack potion(String item, String what) {
        try {
            return Bukkit.getItemFactory().createItemStack("minecraft:" + item + "[potion_contents={potion:\"minecraft:" + what + "\"}]");
        } catch (IllegalArgumentException older) {
            return Bukkit.getItemFactory().createItemStack("minecraft:" + item + "{Potion:\"minecraft:" + what + "\"}");
        }
    }
}
