package com.mcserver.discordbot.game.hub;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Decorations of the seasons, laid on the ready-made village. Pure: they follow from the plan alone, so they can always
 * be taken away again. Only block names that are the same in every version.
 */
final class HubSeasons {

    enum Season { SPRING, SUMMER, AUTUMN, WINTER }

    record Spot(int x, int y, int z) { }

    /** Around the arrival nothing is decorated, so the figures stay clear. */
    private static final double CLEAR = 16;

    private HubSeasons() { }

    /** The season of a setting: a season's name, {@code off}, or anything else for the one of the date. Null for none. */
    static Season of(String setting, LocalDate date) {
        String word = setting.strip().toLowerCase(Locale.ROOT);
        if (word.equals("off")) return null;
        for (Season s : Season.values()) if (s.name().equalsIgnoreCase(word)) return s;
        return switch (date.getMonth()) {
            case MARCH, APRIL, MAY -> Season.SPRING;
            case JUNE, JULY, AUGUST -> Season.SUMMER;
            case SEPTEMBER, OCTOBER, NOVEMBER -> Season.AUTUMN;
            default -> Season.WINTER;
        };
    }

    /** The blocks a season changes, lowest first within a column. */
    static Map<Spot, String> decorations(HubPlan plan, Season season) {
        Map<Spot, String> out = new LinkedHashMap<>();
        for (int x = HubPlan.MIN_X; x <= HubPlan.MAX_X; x++) {
            for (int z = HubPlan.MIN_Z; z <= HubPlan.MAX_Z; z++) {
                if (Math.hypot(x - HubPlan.SPAWN.x(), z - HubPlan.SPAWN.z()) <= CLEAR) continue;
                boolean top = true;
                for (int y = HubPlan.MAX_Y; y >= HubPlan.MIN_Y; y--) {
                    String b = plan.at(x, y, z);
                    if (b == null) continue;
                    if (b.contains("_leaves")) leaves(out, season, x, y, z);
                    if (top) surface(out, season, x, y, z, b);
                    top = false;
                }
            }
        }
        return out;
    }

    private static void leaves(Map<Spot, String> out, Season season, int x, int y, int z) {
        double n = HubCanvas.chance(x, y * 7 + 1, z);
        if (season == Season.AUTUMN && n < 0.6) out.put(new Spot(x, y, z), n < 0.3 ? "orange_terracotta" : n < 0.45 ? "yellow_terracotta" : "nether_wart_block");
        else if (season == Season.SPRING && n < 0.15) out.put(new Spot(x, y, z), "cherry_leaves[persistent=true]");
    }

    private static void surface(Map<Spot, String> out, Season season, int x, int y, int z, String block) {
        if (y >= HubPlan.MAX_Y - 1) return;
        boolean soil = block.startsWith("grass_block") || block.startsWith("moss_block") || block.startsWith("podzol");
        Spot above = new Spot(x, y + 1, z);
        double n = HubCanvas.chance(x, 200, z);
        switch (season) {
            case WINTER -> {
                if ((soil || block.contains("_leaves")) && n < 0.85) out.put(above, "snow[layers=1]");
            }
            case SPRING -> {
                if (!soil) return;
                if (n < 0.03) out.put(above, "pink_petals[flower_amount=3]");
                else if (n < 0.045) out.put(above, "allium");
                else if (n < 0.06) out.put(above, "red_tulip");
                else if (n < 0.07) out.put(above, "lily_of_the_valley");
            }
            case SUMMER -> {
                if (!soil) return;
                if (n < 0.012) {
                    out.put(above, "sunflower[half=lower]");
                    out.put(new Spot(x, y + 2, z), "sunflower[half=upper]");
                } else if (n < 0.03) out.put(above, "poppy");
                else if (n < 0.045) out.put(above, "cornflower");
            }
            case AUTUMN -> {
                if (!soil) return;
                if (n < 0.06) out.put(above, "orange_carpet");
                else if (n < 0.09) out.put(above, "brown_carpet");
                else if (n < 0.096) out.put(above, "pumpkin");
            }
        }
    }

    /** Every place any season touches, each with what may stand there: the plan's block first, then the decorations. */
    static Map<Spot, List<String>> all(HubPlan plan) {
        Map<Spot, List<String>> out = new LinkedHashMap<>();
        for (Season s : Season.values()) {
            decorations(plan, s).forEach((spot, block) -> out.computeIfAbsent(spot, k -> {
                String base = plan.at(k.x(), k.y(), k.z());
                List<String> list = new ArrayList<>();
                list.add(base == null ? "air" : base);
                return list;
            }).add(block));
        }
        return out;
    }
}
