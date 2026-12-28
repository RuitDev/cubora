package com.mcserver.discordbot.game.level;

/** From server XP to a level and the rank that goes with it. Pure. */
public final class ServerLevel {

    public enum Rank {
        NEWCOMER("Newcomer", 1), SETTLER("Settler", 3), EXPLORER("Explorer", 5), ADVENTURER("Adventurer", 10), KNIGHT("Knight", 15),
        CHAMPION("Champion", 20), HERO("Hero", 30), LEGEND("Legend", 40), IMMORTAL("Immortal", 50);

        public final String label;
        /** The first level that has it. */
        public final int level;

        Rank(String label, int level) {
            this.label = label;
            this.level = level;
        }
    }

    private static final int STEP = 25;

    private ServerLevel() { }

    /** The XP a level begins at. Every level takes a bit longer than the one before. */
    public static long start(int level) {
        return (long) STEP * level * (level - 1);
    }

    public static int level(long xp) {
        int level = (int) ((1 + Math.sqrt(1 + 4.0 * Math.max(0, xp) / STEP)) / 2);
        while (start(level + 1) <= xp) level++;
        while (level > 1 && start(level) > xp) level--;
        return level;
    }

    public static Rank rank(int level) {
        Rank out = Rank.NEWCOMER;
        for (Rank r : Rank.values()) if (r.level <= level) out = r;
        return out;
    }

    /** The rank after this one, or null at the top. */
    public static Rank next(Rank rank) {
        return rank.ordinal() + 1 < Rank.values().length ? Rank.values()[rank.ordinal() + 1] : null;
    }
}
