package com.mcserver.discordbot.game.veinminer;

import com.mcserver.discordbot.game.prefs.Prefs;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The {@code veinminer} module: sneak and break one block of an ore vein or a tree trunk, and the rest comes with it.
 * Every further block is broken as the player, so claims, protections, logs and jobs see each one, and the tool wears.
 */
public final class VeinMiner implements Listener {

    private final SettingsService settings;
    private final Set<UUID> busy = new HashSet<>();

    public VeinMiner(SettingsService settings) {
        this.settings = settings;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (busy.contains(player.getUniqueId()) || !player.isSneaking() || player.getGameMode() != GameMode.SURVIVAL) return;
        if (!player.hasPermission("cubora.veinminer") || !Prefs.on(player.getUniqueId(), Prefs.VEIN_MINER)) return;
        Block first = event.getBlock();
        Material type = first.getType();
        if (!counts(type, player.getInventory().getItemInMainHand())) return;

        int max = (int) settings.getInt("veinminer.max-blocks");
        ArrayDeque<Block> open = new ArrayDeque<>();
        Set<Block> seen = new HashSet<>();
        open.add(first);
        seen.add(first);
        busy.add(player.getUniqueId());
        try {
            int broken = 1;
            while (!open.isEmpty() && broken < max) {
                Block at = open.poll();
                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            Block next = at.getRelative(x, y, z);
                            if (broken >= max || !seen.add(next) || next.getType() != type) continue;
                            // The last use of a tool stays with the player.
                            if (!counts(type, player.getInventory().getItemInMainHand())) return;
                            if (player.breakBlock(next)) {
                                broken++;
                                open.add(next);
                            }
                        }
                    }
                }
            }
        } finally {
            busy.remove(player.getUniqueId());
        }
    }

    private boolean counts(Material block, ItemStack tool) {
        String name = block.name();
        String held = tool.getType().name();
        if (tool.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable worn && tool.getType().getMaxDurability() > 0
                && tool.getType().getMaxDurability() - worn.getDamage() <= 1) return false;
        if ((name.endsWith("_ORE") || name.equals("ANCIENT_DEBRIS")) && settings.getBoolean("veinminer.ores")) return held.endsWith("_PICKAXE");
        boolean log = name.endsWith("_LOG") || name.endsWith("_STEM") && (name.startsWith("CRIMSON") || name.startsWith("WARPED"));
        return log && settings.getBoolean("veinminer.trees") && held.endsWith("_AXE") && !held.endsWith("_PICKAXE");
    }
}
