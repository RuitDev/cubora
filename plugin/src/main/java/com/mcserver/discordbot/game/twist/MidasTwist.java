package com.mcserver.discordbot.game.twist;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerMoveEvent;

/** The ground turns to gold where somebody walks. */
final class MidasTwist extends WideTwist {

    static final Info INFO = Info.of("midas-touch", "Midas touch", "Whatever ground you walk on turns into solid gold.", "GOLD_BLOCK", MidasTwist::new)
            .how("Earth, stone and sand become gold blocks under your feet.", "Mine your own trail to get rich. Protected land stays as it is.");

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!stage.plays(p)) return;
        Block floor = stage.floor(p);
        if (floor != null && Stage.natural(floor) && !stays(floor) && allowed(p, floor)) floor.setType(Material.GOLD_BLOCK, false);
    }
}
