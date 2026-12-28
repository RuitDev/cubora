package com.mcserver.discordbot.game.veinminer;

import org.bukkit.plugin.Plugin;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.Bukkit;
import net.kyori.adventure.text.Component;
import com.mcserver.discordbot.game.util.Msg;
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
 * The {@code veinminer} module: sneak and break one block of an ore vein or of a grown tree, and the rest comes with it.
 * A sapling takes the place of the tree. Logs of buildings break one by one.
 * Every further block is broken as the player, so claims, protections, logs and jobs see each one, and the tool wears.
 */
public final class VeinMiner implements Listener {

    private final Plugin plugin;
    private final SettingsService settings;
    private final Set<UUID> busy = new HashSet<>();

    public VeinMiner(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (busy.contains(player.getUniqueId()) || !player.isSneaking() || player.getGameMode() != GameMode.SURVIVAL) return;
        if (!player.hasPermission("cubora.veinminer") || !Prefs.on(player.getUniqueId(), Prefs.VEIN_MINER)) return;
        Block first = event.getBlock();
        Material type = first.getType();
        int max = (int) settings.getInt("veinminer.max-blocks");
        if (Trees.isLog(type.name())) {
            if (settings.getBoolean("veinminer.trees")) fell(player, first, max);
            return;
        }
        if (!counts(type, player.getInventory().getItemInMainHand())) return;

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

    private void fell(Player player, Block first, int max) {
        Trees.Tree tree = Trees.of(first, max);
        if (tree == null) return;
        if (!usable(player.getInventory().getItemInMainHand(), "_AXE")) {
            player.sendActionBar(Component.text(Msg.tr(player, "With an axe the whole tree comes down.")));
            return;
        }
        Material type = first.getType();
        busy.add(player.getUniqueId());
        try {
            for (Block log : tree.logs()) {
                if (log.equals(first) || log.getType() != type) continue;
                if (!usable(player.getInventory().getItemInMainHand(), "_AXE")) break; // the last use of a tool stays with the player
                player.breakBlock(log);
            }
        } finally {
            busy.remove(player.getUniqueId());
        }
        Material sapling = settings.getBoolean("veinminer.replant") ? Material.getMaterial(Trees.sapling(type.name())) : null;
        // The first block is still there: it breaks after this event.
        if (sapling != null) Bukkit.getScheduler().runTask(plugin, () -> tree.feet().stream().limit(Trees.saplings(type.name(), tree.feet().size())).forEach(at -> {
            BlockData young = sapling.createBlockData();
            if (at.getType().isAir() && at.canPlace(young)) at.setBlockData(young);
        }));
    }

    private boolean counts(Material block, ItemStack tool) {
        String name = block.name();
        return (name.endsWith("_ORE") || name.equals("ANCIENT_DEBRIS")) && settings.getBoolean("veinminer.ores") && usable(tool, "_PICKAXE");
    }

    /** The right tool, with more than one use left. */
    private static boolean usable(ItemStack tool, String kind) {
        int uses = tool.getType().getMaxDurability();
        return tool.getType().name().endsWith(kind) && (uses <= 0 || !(tool.getItemMeta() instanceof Damageable worn) || uses - worn.getDamage() > 1);
    }
}
