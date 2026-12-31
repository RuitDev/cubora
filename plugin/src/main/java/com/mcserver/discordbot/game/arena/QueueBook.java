package com.mcserver.discordbot.game.arena;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Who waits for which arena, first come first served. A player can wait for several. Pure, main thread only. */
public final class QueueBook {

    private final Map<Long, LinkedHashSet<UUID>> lines = new HashMap<>();
    private final Map<UUID, LinkedHashSet<Long>> where = new HashMap<>();

    /** Puts a player at the end of a line, leaving any other line. */
    public void join(UUID player, long arena) {
        if (in(player, arena)) return;
        leave(player);
        also(player, arena);
    }

    /** Puts a player at the end of a line too. Whichever starts first takes them out of the others. */
    public void also(UUID player, long arena) {
        lines.computeIfAbsent(arena, k -> new LinkedHashSet<>()).add(player);
        where.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(arena);
    }

    /** Leaves every line, and returns which they were. */
    public Set<Long> leave(UUID player) {
        Set<Long> all = where.remove(player);
        if (all == null) return Set.of();
        for (long arena : all) lines.get(arena).remove(player);
        return all;
    }

    /** The arenas the player waits for. */
    public Set<Long> of(UUID player) {
        return where.getOrDefault(player, new LinkedHashSet<>());
    }

    public boolean in(UUID player, long arena) {
        return of(player).contains(arena);
    }

    public Set<UUID> waiting(long arena) {
        Set<UUID> line = lines.get(arena);
        return line == null ? Set.of() : Set.copyOf(line);
    }

    public int size(long arena) {
        Set<UUID> line = lines.get(arena);
        return line == null ? 0 : line.size();
    }

    /** Takes up to {@code max} players from the front of a line. */
    public List<UUID> take(long arena, int max) {
        List<UUID> out = new ArrayList<>();
        LinkedHashSet<UUID> line = lines.get(arena);
        if (line == null) return out;
        for (UUID u : line) {
            if (out.size() == max) break;
            out.add(u);
        }
        for (UUID u : out) leave(u);
        return out;
    }

    /** Empties a line and returns who was in it. */
    public List<UUID> clear(long arena) {
        return take(arena, Integer.MAX_VALUE);
    }

    public void clear() {
        lines.clear();
        where.clear();
    }
}
