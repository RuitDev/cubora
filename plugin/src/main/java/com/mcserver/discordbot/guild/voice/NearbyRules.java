package com.mcserver.discordbot.guild.voice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Who talks with whom when voice follows the distance in Minecraft. Pure. */
public final class NearbyRules {

    public static final String SWITCH = "voice.nearby";
    public static final String BLOCKS = "voice.nearby-blocks";
    /** The channel people join to take part. The bot makes it. */
    public static final String LOBBY = "voice.nearby-lobby-id";
    /** The rooms the bot made for groups. */
    public static final String ROOMS = "voice.nearby-room-ids";
    public static final int DEFAULT_BLOCKS = 32;
    public static final int MIN_BLOCKS = 8;
    public static final int MAX_BLOCKS = 200;
    public static final int MAX_ROOMS = 20;

    /** Where a member's character stands. {@code room} is the group room they are in now, or null. */
    public record Spot(String member, String world, double x, double y, double z, String room) { }

    /** @param inRoom the members of each existing room; @param without the groups no existing room was left for */
    public record Plan(Map<String, Set<String>> inRoom, List<Set<String>> without) {
        /** The room this member belongs in, or null for the lobby. */
        public String roomOf(String member) {
            for (Map.Entry<String, Set<String>> e : inRoom.entrySet()) if (e.getValue().contains(member)) return e.getKey();
            return null;
        }

        public boolean waiting(String member) {
            return without.stream().anyMatch(g -> g.contains(member));
        }
    }

    private NearbyRules() { }

    /** How far two people who already talk may drift apart, so that nobody hops in and out at the border. */
    static double keep(int blocks) {
        return blocks + Math.max(4, blocks / 4.0);
    }

    private static boolean near(Spot a, Spot b, int blocks) {
        if (!a.world().equals(b.world())) return false;
        double limit = a.room() != null && a.room().equals(b.room()) ? keep(blocks) : blocks;
        double x = a.x() - b.x(), y = a.y() - b.y(), z = a.z() - b.z();
        return x * x + y * y + z * z <= limit * limit;
    }

    /** Groups of two or more. A chain counts: whoever is near one of the group is in it. */
    public static List<Set<String>> groups(List<Spot> spots, int blocks) {
        List<Set<String>> out = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < spots.size(); i++) {
            if (!seen.add(i)) continue;
            List<Integer> open = new ArrayList<>(List.of(i));
            for (int at = 0; at < open.size(); at++) {
                for (int j = 0; j < spots.size(); j++) {
                    if (!seen.contains(j) && near(spots.get(open.get(at)), spots.get(j), blocks)) {
                        seen.add(j);
                        open.add(j);
                    }
                }
            }
            if (open.size() < 2) continue;
            Set<String> group = new TreeSet<>();
            for (int k : open) group.add(spots.get(k).member());
            out.add(group);
        }
        out.sort(Comparator.comparingInt((Set<String> g) -> g.size()).reversed());
        return out;
    }

    /** Gives each group a room: the one most of them are in already, else an empty one, so that few people move. */
    public static Plan plan(List<Spot> spots, List<String> rooms, int blocks) {
        Map<String, String> now = new HashMap<>();
        for (Spot s : spots) if (s.room() != null) now.put(s.member(), s.room());
        Map<String, Set<String>> inRoom = new LinkedHashMap<>();
        List<Set<String>> later = new ArrayList<>();
        for (Set<String> group : groups(spots, blocks)) {
            Map<String, Integer> votes = new HashMap<>();
            for (String member : group) {
                String room = now.get(member);
                if (room != null && rooms.contains(room) && !inRoom.containsKey(room)) votes.merge(room, 1, Integer::sum);
            }
            String best = rooms.stream().filter(votes::containsKey).max(Comparator.comparingInt(votes::get)).orElse(null);
            if (best == null) later.add(group);
            else inRoom.put(best, group);
        }
        List<Set<String>> without = new ArrayList<>();
        for (Set<String> group : later) {
            String free = rooms.stream().filter(r -> !inRoom.containsKey(r) && !now.containsValue(r)).findFirst()
                    .orElse(rooms.stream().filter(r -> !inRoom.containsKey(r)).findFirst().orElse(null));
            if (free == null) without.add(group);
            else inRoom.put(free, group);
        }
        return new Plan(inRoom, without);
    }
}
