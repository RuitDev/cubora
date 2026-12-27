package com.mcserver.discordbot.game.twist;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Whoever stands still gets hurt. */
final class KeepMovingTwist extends Twist {

    static final Info INFO = Info.of("keep-moving", "Never stop moving", "Stand still for more than two seconds and you get hurt.", "LEATHER_BOOTS", KeepMovingTwist::new)
            .how("Keep walking, also while you craft, look into chests or mine.", "You have ten seconds to look around first.");

    /** Seconds of standing still that cost nothing. */
    private static final int FREE = 2;
    private static final int GRACE = 10;
    private static final double DAMAGE = 2;

    private final Map<UUID, Location> last = new HashMap<>();
    /** Seconds somebody has stood; below 0 they have time left. */
    private final Map<UUID, Integer> still = new HashMap<>();

    static boolean stood(Location before, Location now) {
        return before != null && before.getWorld() == now.getWorld() && before.distanceSquared(now) < 0.25;
    }

    @Override
    protected void enter(Player p) {
        still.put(p.getUniqueId(), -GRACE);
    }

    @Override
    protected void second() {
        for (Player p : stage.players()) {
            UUID id = p.getUniqueId();
            Location now = p.getLocation();
            boolean stood = stood(last.put(id, now), now) && !p.isSleeping();
            int before = still.getOrDefault(id, 0);
            if (before < 0) {
                still.put(id, before + 1);
                continue;
            }
            int seconds = stood ? before + 1 : 0;
            still.put(id, seconds);
            if (seconds > FREE) {
                stage.hint(p, "§cMove!");
                p.damage(DAMAGE);
            } else if (seconds > 0) stage.hint(p, "§6Keep moving!");
        }
    }

    @Override
    protected void leave(Player p) {
        last.remove(p.getUniqueId());
        still.remove(p.getUniqueId());
    }
}
