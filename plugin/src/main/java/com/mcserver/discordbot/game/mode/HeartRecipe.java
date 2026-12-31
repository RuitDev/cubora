package com.mcserver.discordbot.game.mode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What a heart is crafted from: nine places of a crafting table, "" where nothing goes. Pure. */
final class HeartRecipe {

    static final int PLACES = 9;
    /** Ready ones to choose from, the first is what a server starts with. */
    static final String TOTEMS = "TOTEM_OF_UNDYING,DIAMOND_BLOCK,TOTEM_OF_UNDYING,DIAMOND_BLOCK,HEART_OF_THE_SEA,DIAMOND_BLOCK,TOTEM_OF_UNDYING,DIAMOND_BLOCK,TOTEM_OF_UNDYING";
    static final String BEACON = ",GOLDEN_APPLE,,GOLDEN_APPLE,BEACON,GOLDEN_APPLE,,GOLDEN_APPLE,";
    static final String STAR = ",DIAMOND,,DIAMOND,NETHER_STAR,DIAMOND,,DIAMOND,";

    private HeartRecipe() { }

    /** The nine places; a name that is no item leaves its place empty. */
    static List<String> parse(String text, Predicate<String> known) {
        String[] names = text.split(",", -1);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < PLACES; i++) {
            String name = i < names.length ? names[i].strip().toUpperCase(java.util.Locale.ROOT) : "";
            out.add(!name.isEmpty() && known.test(name) ? name : "");
        }
        return out;
    }

    static String with(List<String> places, int at, String name) {
        List<String> next = new ArrayList<>(places);
        next.set(at, name);
        return String.join(",", next);
    }

    static boolean empty(List<String> places) {
        return places.stream().allMatch(String::isEmpty);
    }

    /** Rows for Minecraft without empty edges, a letter from a to i for each place; none when nothing is chosen. */
    static String[] shape(List<String> places) {
        int top = 3, bottom = -1, left = 3, right = -1;
        for (int i = 0; i < PLACES; i++) {
            if (places.get(i).isEmpty()) continue;
            top = Math.min(top, i / 3);
            bottom = Math.max(bottom, i / 3);
            left = Math.min(left, i % 3);
            right = Math.max(right, i % 3);
        }
        String[] rows = new String[Math.max(0, bottom - top + 1)];
        for (int y = top; y <= bottom; y++) {
            StringBuilder row = new StringBuilder();
            for (int x = left; x <= right; x++) row.append(places.get(y * 3 + x).isEmpty() ? ' ' : (char) ('a' + y * 3 + x));
            rows[y - top] = row.toString();
        }
        return rows;
    }
}
