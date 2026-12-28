package com.mcserver.discordbot.game.arena;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;

/** Puts lists of items, written as in {@link DuelKit}, into an inventory. */
public final class KitItems {

    private KitItems() { }

    /** Whether this version of Minecraft has it. */
    static boolean known(DuelKit.Item i) {
        return i.item().indexOf(':') > 0 || Material.getMaterial(i.item().toUpperCase(Locale.ROOT)) != null;
    }

    /** The item of a line without a place, or null when this version does not know it. */
    public static ItemStack item(String line) {
        DuelKit.Item i = DuelKit.Item.parse("+ " + line);
        return known(i) ? DuelItems.make(i) : null;
    }

    /** Fills an empty inventory. */
    public static void give(Player p, List<String> lines) {
        put(p, lines.stream().map(DuelKit.Item::parse).toList());
    }

    static void put(Player p, List<DuelKit.Item> items) {
        var inv = p.getInventory();
        for (DuelKit.Item i : items) {
            if (!known(i)) continue;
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
