package com.mcserver.discordbot.game.twist;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Every few seconds all pockets are mixed up. */
final class ShuffleTwist extends Twist {

    static final Info INFO = Info.of("shuffle", "Shuffled pockets", "Every 20 seconds everything you carry changes its place.", "HOPPER", ShuffleTwist::new)
            .how("Your sword may be a stack of dirt a moment later. Look before you hit.", "Nothing gets lost, and your armor stays on.");

    private static final int SECONDS = 20;

    private int clock;

    @Override
    protected void second() {
        if (++clock < SECONDS) return;
        clock = 0;
        for (Player p : stage.players()) {
            List<ItemStack> all = Arrays.asList(p.getInventory().getStorageContents());
            Collections.shuffle(all, ThreadLocalRandom.current());
            p.getInventory().setStorageContents(all.toArray(ItemStack[]::new));
            stage.hint(p, "§dShuffled!");
        }
    }
}
