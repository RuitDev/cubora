package com.mcserver.discordbot.game.loadout;

import com.mcserver.discordbot.game.arena.KitItems;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * How players sort the items of a kit, and the kits they made themselves. A layout only says which item goes where, so
 * it can never give more than the kit has: what it does not name stays where the kit puts it. Main thread only.
 */
public final class Loadouts {

    /** The hotbar, the rest of the inventory, and one more for the off hand. */
    static final int SLOTS = 37;
    static final int OFF = 36;
    public static final int OWN = 3;

    private final PlayerSaves saves;

    public Loadouts(PlayerSaves saves) {
        this.saves = saves;
    }

    // ---- sorting a kit that is given

    static ItemStack[] read(Player p) {
        ItemStack[] out = new ItemStack[SLOTS];
        for (int i = 0; i < OFF; i++) out[i] = p.getInventory().getItem(i);
        ItemStack off = p.getInventory().getItemInOffHand();
        out[OFF] = off.getType().isAir() ? null : off;
        return out;
    }

    static void write(Player p, ItemStack[] items) {
        for (int i = 0; i < OFF; i++) p.getInventory().setItem(i, items[i]);
        p.getInventory().setItem(EquipmentSlot.OFF_HAND, items[OFF]);
    }

    /**
     * A name for every stack that is the same each time the kit is given: what it is, which of several kinds of that
     * (two potions, say), and which of several equal stacks.
     */
    static String[] keys(ItemStack[] items) {
        String[] out = new String[items.length];
        Map<String, List<ItemStack>> kinds = new HashMap<>();
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null || items[i].getType().isAir()) continue;
            String name = items[i].getType().name().toLowerCase(Locale.ROOT);
            if (name.endsWith("_wool")) name = "wool"; // the colour is the team's
            List<ItemStack> same = kinds.computeIfAbsent(name, k -> new ArrayList<>());
            int kind = 0;
            while (kind < same.size() && !same.get(kind).isSimilar(items[i])) kind++;
            if (kind == same.size()) same.add(items[i]);
            String key = name + "." + kind;
            out[i] = key + "#" + (seen.merge(key, 1, Integer::sum) - 1);
        }
        return out;
    }

    /** From which place each place gets its item, or -1. Pure. */
    static int[] arrange(String[] have, Map<Integer, String> want) {
        int[] from = new int[have.length];
        java.util.Arrays.fill(from, -1);
        Map<String, Integer> where = new HashMap<>();
        for (int i = 0; i < have.length; i++) if (have[i] != null) where.put(have[i], i);
        want.forEach((slot, key) -> {
            if (slot < 0 || slot >= from.length || !where.containsKey(key)) return;
            from[slot] = where.remove(key);
        });
        // What is left stays where it was, or goes to the first free place behind the hotbar.
        List<Integer> rest = new ArrayList<>(new java.util.TreeSet<>(where.values()));
        rest.removeIf(i -> {
            if (from[i] >= 0) return false;
            from[i] = i;
            return true;
        });
        for (int i : rest) {
            int free = 9;
            while (free < OFF && from[free] >= 0) free++;
            if (free == OFF) for (free = 0; free < OFF && from[free] >= 0; free++);
            if (free == OFF) free = from[OFF] < 0 ? OFF : -1;
            if (free >= 0) from[free] = i;
        }
        return from;
    }

    static Map<Integer, String> parse(String layout) {
        Map<Integer, String> out = new TreeMap<>();
        if (layout == null) return out;
        for (String part : layout.split(";")) {
            int eq = part.indexOf('=');
            if (eq < 1) continue;
            try {
                int slot = Integer.parseInt(part.substring(0, eq).strip());
                if (slot >= 0 && slot < SLOTS + 4) out.put(slot, part.substring(eq + 1).strip());
            } catch (NumberFormatException ignored) {
                // not a slot
            }
        }
        return out;
    }

    static String write(Map<Integer, String> layout) {
        StringBuilder out = new StringBuilder();
        new TreeMap<>(layout).forEach((slot, key) -> out.append(out.length() == 0 ? "" : ";").append(slot).append('=').append(key));
        return out.toString();
    }

    /** Sorts what they were just given the way they saved it for this kit. */
    public void arrange(Player p, String kit) {
        Map<Integer, String> want = parse(saves.get(p.getUniqueId(), "layout." + kit));
        if (want.isEmpty()) return;
        ItemStack[] have = read(p);
        int[] from = arrange(keys(have), want);
        ItemStack[] now = new ItemStack[SLOTS];
        for (int i = 0; i < SLOTS; i++) now[i] = from[i] < 0 ? null : have[from[i]];
        write(p, now);
        p.getInventory().setHeldItemSlot(0);
    }

    void save(UUID player, String kit, Map<Integer, String> layout) {
        saves.put(player, "layout." + kit, layout == null || layout.isEmpty() ? null : write(layout));
    }

    // ---- kits of their own: 0 to 35 as in the inventory, 36 the off hand, 37 to 40 head to feet

    static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** The kit they fight with, 1 to {@value #OWN}. */
    public int chosen(UUID player) {
        String n = saves.get(player, "own");
        return n != null && n.matches("[1-3]") ? Integer.parseInt(n) : 1;
    }

    void choose(UUID player, int n) {
        saves.put(player, "own", String.valueOf(n));
    }

    String own(UUID player, int n) {
        return saves.get(player, "kit." + n);
    }

    void saveOwn(UUID player, int n, Map<Integer, String> kit) {
        saves.put(player, "kit." + n, kit.isEmpty() ? null : write(kit));
    }

    /** The kit this player has chosen, for {@link #give}, or null when there is none. */
    public String own(UUID player) {
        return own(player, chosen(player));
    }

    /** Fills an empty inventory with a kit somebody made. Only what the palette has gets in. */
    public static void give(Player p, String kit) {
        parse(kit).forEach((slot, what) -> {
            ItemStack item = Palette.read(what);
            if (item == null) return;
            if (slot < OFF) p.getInventory().setItem(slot, item);
            else if (slot == OFF) p.getInventory().setItem(EquipmentSlot.OFF_HAND, item);
            else if (Palette.fits(item, slot - OFF - 1)) p.getInventory().setItem(ARMOUR[slot - OFF - 1], item);
        });
        p.getInventory().setHeldItemSlot(0);
    }

    static ItemStack item(String line) {
        return KitItems.item(line);
    }
}
