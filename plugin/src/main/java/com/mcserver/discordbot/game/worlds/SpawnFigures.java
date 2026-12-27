package com.mcserver.discordbot.game.worlds;

import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.hub.HubFigures;
import com.mcserver.discordbot.game.login.LoginModule;
import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Places;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The small lobby at the spawn of a game world: figures that open the shop and the orders. A figure is only there while
 * its command works in that world. Staff may move them. Main thread.
 */
final class SpawnFigures implements Listener {

    /** The commands that can have a figure, each with its mob and name. */
    static final List<String> COMMANDS = List.of("shop", "orders");
    private static final Map<String, String> LOOKS = Map.of("shop", "villager", "orders", "wandering_trader");
    private static final Map<String, String> NAMES = Map.of("shop", "Shop", "orders", "Orders");
    /** Where staff put a figure is kept with the world like a rule, under this and the command. */
    static final String PLACE = "figure-";

    private final Plugin plugin;
    private final WorldBook book;
    private final HubFigures figures = new HubFigures();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final Map<UUID, Long> clicked = new HashMap<>();
    /** Whether a command works in a world: it is there and its module is on. */
    private BiPredicate<String, String> usable = (world, command) -> false;

    SpawnFigures(Plugin plugin, WorldBook book) {
        this.plugin = plugin;
        this.book = book;
    }

    void usable(BiPredicate<String, String> rule) {
        usable = rule;
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::show, 40, 20));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, figures::look, 40, 3));
    }

    void stop() {
        HandlerList.unregisterAll(this);
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        figures.clear();
        clicked.clear();
    }

    /** Islands in the sky have their own way in, and no ground to stand figures on unless staff choose a place. */
    private static boolean sky(WorldBook.Entry e) {
        return e.kind() == WorldKind.SKYBLOCK || e.kind() == WorldKind.ONEBLOCK;
    }

    /** Whether players who enter this world should arrive at its spawn, where the figures are. */
    boolean lobby(WorldBook.Entry e) {
        return !sky(e) && COMMANDS.stream().anyMatch(c -> usable.test(e.world(), c));
    }

    private void show() {
        List<HubFigures.Wanted> wanted = new ArrayList<>();
        for (WorldBook.Entry e : book.open()) {
            World world = Bukkit.getWorld(e.world());
            if (world == null || world.getPlayers().isEmpty()) continue;
            for (int i = 0; i < COMMANDS.size(); i++) {
                String command = COMMANDS.get(i);
                if (!usable.test(e.world(), command)) continue;
                Location at = place(e, world, command, i == 0 ? -2 : 2);
                if (at != null) wanted.add(new HubFigures.Wanted(command + " " + e.id(), at, LOOKS.get(command), "§e§l" + Msg.tr(null, NAMES.get(command))));
            }
        }
        figures.show(wanted);
    }

    /** Where staff put it, or else a few steps in front of the spawn, {@code side} blocks to the side. */
    private Location place(WorldBook.Entry e, World world, String command, int side) {
        String stored = book.rule(e.id(), PLACE + command);
        SavedLocation own = stored == null || stored.isEmpty() ? null : Places.read(stored);
        // A place on an older map of this world counts no more.
        if (own != null && own.world().equals(e.world())) return own.toLocation();
        if (sky(e)) return null;
        Location spawn = world.getSpawnLocation();
        double yaw = Math.toRadians(spawn.getYaw());
        Location at = spawn.getBlock().getLocation().add(0.5 - Math.sin(yaw) * 3 + Math.cos(yaw) * side, 0, 0.5 + Math.cos(yaw) * 3 + Math.sin(yaw) * side);
        at.setYaw(spawn.getYaw() + 180);
        if (!world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return null;
        for (int up : new int[] {0, 1, -1, 2, -2, 3, -3}) {
            Location there = at.clone().add(0, up, 0);
            if (SafeLocation.isSafe(there)) return there;
        }
        return at;
    }

    // ---- clicks, and nothing happens to a figure

    private void click(Player p, Entity entity, Cancellable e) {
        String key = figures.keyOf(entity);
        if (key == null) return;
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        Long last = clicked.put(p.getUniqueId(), now);
        if ((last == null || now - last > 600) && !LoginModule.waiting(p)) p.performCommand(key.substring(0, key.indexOf(' ')));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEntityEvent e) {
        click(e.getPlayer(), e.getRightClicked(), e);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickAt(PlayerInteractAtEntityEvent e) {
        click(e.getPlayer(), e.getRightClicked(), e);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHit(PrePlayerAttackEntityEvent e) {
        click(e.getPlayer(), e.getAttacked(), e);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (figures.keyOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBurn(EntityCombustEvent e) {
        if (figures.keyOf(e.getEntity()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTrail(EntityBlockFormEvent e) {
        if (figures.keyOf(e.getEntity()) != null) e.setCancelled(true);
    }
}
