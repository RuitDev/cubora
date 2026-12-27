package com.mcserver.discordbot.game.combat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** How a player fights right now when a match says so, over whatever their world says. */
public final class CombatStyle {

    private static final Map<UUID, Boolean> FORCED = new ConcurrentHashMap<>();

    private CombatStyle() { }

    /** True for 1.8, false for today's fighting, null to go by the world again. */
    public static void force(UUID player, Boolean old) {
        if (old == null) FORCED.remove(player);
        else FORCED.put(player, old);
    }

    static Boolean of(UUID player) {
        return FORCED.get(player);
    }
}
