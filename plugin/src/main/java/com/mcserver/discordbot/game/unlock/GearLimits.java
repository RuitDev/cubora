package com.mcserver.discordbot.game.unlock;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** The best gear a server allows: what armour and tools are made of, and how strong each enchantment may be. Pure. */
public final class GearLimits {

    /** Materials that can be a limit. Weaker ones are always allowed; netherite is no limit at all. */
    public enum Tier {
        IRON, DIAMOND, NETHERITE;

        static Tier find(String text) {
            for (Tier t : values()) if (t.name().equalsIgnoreCase(text.trim())) return t;
            return NETHERITE;
        }

        String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** An enchantment with a limit of its own. {@code id} is Minecraft's name for it. */
    public record Enchant(String id, String label, int max) {
        public String key() {
            return "gearlimits." + id.replace('_', '-');
        }
    }

    public static final List<Enchant> ENCHANTS = List.of(
            new Enchant("protection", "Protection", 4), new Enchant("blast_protection", "Blast Protection", 4), new Enchant("thorns", "Thorns", 3),
            new Enchant("sharpness", "Sharpness", 5), new Enchant("fire_aspect", "Fire Aspect", 2), new Enchant("knockback", "Knockback", 2), new Enchant("looting", "Looting", 3), new Enchant("power", "Power", 5),
            new Enchant("efficiency", "Efficiency", 5), new Enchant("fortune", "Fortune", 3), new Enchant("unbreaking", "Unbreaking", 3), new Enchant("mending", "Mending", 1));

    private static final Pattern ARMOUR = Pattern.compile("(IRON|DIAMOND|NETHERITE)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS)");
    private static final Pattern TOOL = Pattern.compile("(IRON|DIAMOND|NETHERITE)_(SWORD|PICKAXE|AXE|SHOVEL|HOE|SPEAR)");

    private GearLimits() { }

    /** Which limit an item breaks, "armor" or "tools", or null when it is allowed. */
    static String broken(String material, Tier armour, Tier tools) {
        if (above(ARMOUR, material, armour)) return "armor";
        return above(TOOL, material, tools) ? "tools" : null;
    }

    private static boolean above(Pattern kind, String material, Tier most) {
        var m = kind.matcher(material);
        return m.matches() && Tier.valueOf(m.group(1)).compareTo(most) > 0;
    }

    static Enchant find(String id) {
        for (Enchant e : ENCHANTS) if (e.id().equals(id)) return e;
        return null;
    }

    /** The level that is left of an enchantment. A limit at Minecraft's own maximum does not touch stronger custom items. */
    static int allowed(Enchant e, int level, long limit) {
        return limit >= e.max() ? level : (int) Math.min(level, Math.max(0, limit));
    }
}
