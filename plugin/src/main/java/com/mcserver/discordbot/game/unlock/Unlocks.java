package com.mcserver.discordbot.game.unlock;

import java.util.Locale;
import java.util.regex.Pattern;

/** What unlocks on which day. Pure. */
public final class Unlocks {

    /** What is locked at first, in the order it is shown. */
    public enum Stage {
        IRON("Iron gear", 1), DIAMOND("Diamond gear", 3), NETHERITE("Netherite gear", 7), ELYTRA("The elytra", 10), NETHER("The Nether", 1), END("The End", 1);

        public final String label;
        /** The day it unlocks unless somebody chose another. */
        public final int usual;

        Stage(String label, int usual) {
            this.label = label;
            this.usual = usual;
        }

        public String key() {
            return "unlocks." + name().toLowerCase(Locale.ROOT) + "-day";
        }

        public String minutesKey() {
            return "unlocks." + name().toLowerCase(Locale.ROOT) + "-minutes";
        }
    }

    private static final Pattern GEAR = Pattern.compile("(IRON|DIAMOND|NETHERITE)_(HELMET|CHESTPLATE|LEGGINGS|BOOTS|SWORD|PICKAXE|AXE|SHOVEL|HOE|SPEAR)");
    static final long DAY_SECONDS = 24 * 60 * 60;
    static final long DAY_TICKS = 24000;
    static final long MINUTE_TICKS = 1200;
    /** The longest wait in minutes: 14 days. */
    public static final long MOST_MINUTES = 14 * 24 * 60;

    private Unlocks() { }

    /** The stage an item belongs to, by the name of its material, or null when it is never locked. */
    public static Stage of(String material) {
        if (material.equals("ELYTRA")) return Stage.ELYTRA;
        var m = GEAR.matcher(material);
        return m.matches() ? Stage.valueOf(m.group(1)) : null;
    }

    /** The first day is day 1. */
    public static long day(long passed, long length) {
        return 1 + Math.max(0, passed) / length;
    }

    /**
     * How long something stays locked, or -1 for ever.
     *
     * @param day     the day it unlocks: 1 is from the start, 0 is never
     * @param minutes counts instead of the day when it is more than 0
     * @param length  of a day, and {@code minute} of a minute, in the same unit as the answer
     */
    static long wait(long day, long minutes, long length, long minute) {
        if (day < 1) return -1;
        return minutes > 0 ? minutes * minute : (day - 1) * length;
    }
}
