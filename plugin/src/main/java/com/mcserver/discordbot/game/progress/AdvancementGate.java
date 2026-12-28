package com.mcserver.discordbot.game.progress;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.function.Predicate;

/** Keeps Minecraft's own advancements to the worlds where achievements count. Recipes are learned everywhere. */
public final class AdvancementGate implements Listener {

    private final Predicate<String> world;

    /** @param world whether achievements count in the server world with this name */
    public AdvancementGate(Predicate<String> world) {
        this.world = world;
    }

    @EventHandler(ignoreCancelled = true)
    public void onCriterion(PlayerAdvancementCriterionGrantEvent e) {
        if (e.getAdvancement().getDisplay() != null && !world.test(e.getPlayer().getWorld().getName())) e.setCancelled(true);
    }
}
