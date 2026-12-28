package com.mcserver.discordbot.game.level;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code levels} module: server XP, one score for the whole server that has nothing to do with Minecraft's XP.
 * Playing earns it in every world and every game, and it gives a level and a rank: {@code /level}.
 */
public final class LevelsModule implements Listener, CommandExecutor, TabCompleter {

    private static final int MINUTE = 5;
    private static final int MONSTER = 1;
    private static final int PLAYER = 15;
    private static final int ADVANCEMENT = 20;
    private static final int WIN = 30;
    private static final int ACHIEVEMENT = 50;
    private static final int QUEST = 20;
    /** The same victim counts once in this time, so friends can't farm each other. */
    private static final long AGAIN_MILLIS = 10 * 60_000L;

    private final Plugin plugin;
    private final Database db;
    /** Of who is online. */
    private final Map<UUID, Long> xp = new ConcurrentHashMap<>();
    /** Earned, but not written yet. */
    private final Map<UUID, Long> earned = new ConcurrentHashMap<>();
    private final Map<UUID, Location> stood = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> killed = new HashMap<>();
    private BukkitTask minute;
    private volatile boolean on;

    public LevelsModule(Plugin plugin, Database db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void start() {
        on = true;
        for (Player p : Bukkit.getOnlinePlayers()) load(p.getUniqueId());
        minute = Bukkit.getScheduler().runTaskTimer(plugin, this::minute, 20 * 60, 20 * 60);
    }

    public void stop() {
        on = false;
        if (minute != null) minute.cancel();
        minute = null;
        for (UUID id : List.copyOf(earned.keySet())) write(id);
        xp.clear();
        stood.clear();
        killed.clear();
    }

    private void load(UUID id) {
        db.async(() -> {
            long stored = stored(id);
            // What came in meanwhile is in there already, or waits to be written.
            if (on && Bukkit.getPlayer(id) != null) xp.put(id, stored + earned.getOrDefault(id, 0L));
        });
    }

    private long stored(UUID id) {
        Long v = db.queryOne("SELECT xp FROM mc_server_xp WHERE uuid = ?", r -> r.getLong(1), id.toString());
        return v == null ? 0 : v;
    }

    private void write(UUID id) {
        Long more = earned.remove(id);
        if (more == null) return;
        db.async(() -> db.update("INSERT INTO mc_server_xp(uuid, xp) VALUES (?,?) ON CONFLICT(uuid) DO UPDATE SET xp = xp + excluded.xp", id.toString(), more));
    }

    // ---- earning

    /** Main thread. */
    private void earn(UUID id, long amount) {
        if (!on || amount <= 0) return;
        earned.merge(id, amount, Long::sum);
        Long before = xp.get(id);
        if (before == null) return; // offline, or not loaded yet
        xp.put(id, before + amount);
        int was = ServerLevel.level(before);
        int now = ServerLevel.level(before + amount);
        Player p = Bukkit.getPlayer(id);
        if (now == was || p == null) return;
        ServerLevel.Rank rank = ServerLevel.rank(now);
        if (rank != ServerLevel.rank(was)) {
            Msg.ok(p, "Server level " + now + ". Your new rank: " + Msg.tr(p, rank.label) + "!");
            p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1);
        } else p.sendActionBar(net.kyori.adventure.text.Component.text(Msg.tr(p, "Server level") + " " + now, net.kyori.adventure.text.format.NamedTextColor.GREEN));
    }

    private void minute() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location now = p.getLocation();
            Location before = stood.put(p.getUniqueId(), now);
            // Standing still for a whole minute is not playing.
            if (before != null && !before.equals(now)) earn(p.getUniqueId(), MINUTE);
        }
        for (UUID id : List.copyOf(earned.keySet())) write(id);
    }

    /** Something another part of the plugin counts, such as a won match. Any thread. */
    public void counted(UUID id, String counter, long times) {
        int each = switch (counter) {
            case Counters.MATCHES_WON -> WIN;
            case Counters.QUESTS -> QUEST;
            case Counters.EVENTS_PLACED -> WIN;
            default -> 0;
        };
        if (on && each > 0) Tasks.sync(plugin, () -> earn(id, each * times));
    }

    /** Any thread. */
    public void achieved(UUID id) {
        if (on) Tasks.sync(plugin, () -> earn(id, ACHIEVEMENT));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMonster(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && e.getEntity() instanceof Enemy && killer.getGameMode() != GameMode.CREATIVE) earn(killer.getUniqueId(), MONSTER);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer == e.getEntity()) return;
        long now = System.currentTimeMillis();
        Long last = killed.computeIfAbsent(killer.getUniqueId(), k -> new HashMap<>()).put(e.getEntity().getUniqueId(), now);
        if (last == null || now - last >= AGAIN_MILLIS) earn(killer.getUniqueId(), PLAYER);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent e) {
        if (e.getAdvancement().getDisplay() != null) earn(e.getPlayer().getUniqueId(), ADVANCEMENT);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        write(id);
        xp.remove(id);
        stood.remove(id);
        killed.remove(id);
    }

    // ---- showing

    /** "5 Explorer" for someone online, or "" while the module is off. Any thread. */
    public String shown(UUID id) {
        Long have = on ? xp.get(id) : null;
        if (have == null) return "";
        int level = ServerLevel.level(have);
        return level + " " + Msg.tr(null, ServerLevel.rank(level).label);
    }

    private record Top(String name, long xp) { }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("top")) {
            for (UUID id : List.copyOf(earned.keySet())) write(id);
            Tasks.db(plugin, db, () -> db.query("SELECT COALESCE(p.name, x.uuid), x.xp FROM mc_server_xp x LEFT JOIN players p ON p.uuid = x.uuid ORDER BY x.xp DESC, x.uuid LIMIT 10",
                    r -> new Top(r.getString(1), r.getLong(2))), rows -> {
                if (rows == null || rows.isEmpty()) {
                    Msg.info(sender, "Nobody has server XP yet.");
                    return;
                }
                int place = 0;
                for (Top t : rows) {
                    int level = ServerLevel.level(t.xp());
                    Msg.raw(sender, "§7" + ++place + ". §f" + t.name() + " §a" + level + " §7" + Msg.tr(sender, ServerLevel.rank(level).label));
                }
            });
            return true;
        }
        Player who = args.length == 1 ? Bukkit.getPlayerExact(args[0]) : sender instanceof Player p ? p : null;
        Long have = who == null ? null : xp.get(who.getUniqueId());
        if (have == null) {
            Msg.info(sender, args.length == 1 && who == null ? "That player has to be online." : "Usage: /level [player | top]");
            return true;
        }
        int level = ServerLevel.level(have);
        ServerLevel.Rank rank = ServerLevel.rank(level);
        ServerLevel.Rank next = ServerLevel.next(rank);
        Msg.info(sender, (who == sender ? "" : who.getName() + ": ") + "Server level §a" + level + "§7, §f" + Msg.tr(sender, rank.label) + "§7.");
        Msg.info(sender, "§f" + (have - ServerLevel.start(level)) + "§7 of " + (ServerLevel.start(level + 1) - ServerLevel.start(level)) + " XP to level " + (level + 1) + "."
                + (next == null ? "" : " " + Msg.tr(sender, next.label) + " starts at level " + next.level + "."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        List<String> out = new java.util.ArrayList<>(List.of("top"));
        for (Player p : Bukkit.getOnlinePlayers()) if (!(sender instanceof Player me) || me.canSee(p)) out.add(p.getName());
        return Lookup.matching(out, args);
    }
}
