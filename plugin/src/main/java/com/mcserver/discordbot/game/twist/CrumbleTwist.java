package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** The block somebody steps on breaks away under them, and is back a little later. */
final class CrumbleTwist extends WideTwist {

    static final Info INFO = Info.of("crumble", "Crumbling floor", "Every block you step on breaks away a moment later. Keep running.", "GRAVEL", CrumbleTwist::new)
            .how("Do not stop: the block under you is gone in half a second.", "Blocks come back after 8 seconds. Chests and protected land stay.");

    private static final int HOLDS_TICKS = 12;
    private static final int GONE_TICKS = 160;
    private static final int MOST = 400;

    /** What is about to break or is gone. Null as long as it still stands. */
    private final Map<Block, BlockData> gone = new LinkedHashMap<>();

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        step(e.getPlayer());
    }

    @Override
    protected void second() {
        for (Player p : stage.players()) step(p); // standing still is no way out
    }

    private void step(Player p) {
        if (!stage.plays(p) || gone.size() >= MOST) return;
        Block floor = stage.floor(p);
        if (floor == null || gone.containsKey(floor) || stays(floor) || !allowed(p, floor)) return;
        gone.put(floor, null);
        stage.later(HOLDS_TICKS, () -> fall(floor));
    }

    private void fall(Block b) {
        if (!gone.containsKey(b)) return;
        if (b.getType() == Material.AIR || stays(b)) {
            gone.remove(b);
            return;
        }
        gone.put(b, b.getBlockData());
        b.setType(Material.AIR, false);
        stage.later(GONE_TICKS, () -> back(b));
    }

    private void back(Block b) {
        BlockData was = gone.remove(b);
        if (was == null) return;
        if (!b.getType().isAir()) b.breakNaturally(); // built into the hole: handed back as an item
        b.setBlockData(was, false);
        for (Player p : stage.everyone()) {
            if (p.getLocation().getBlock().equals(b)) p.teleport(p.getLocation().add(0, 1, 0));
        }
    }

    @Override
    protected void stop() {
        for (Block b : new HashMap<>(gone).keySet()) back(b);
        gone.clear();
    }
}
