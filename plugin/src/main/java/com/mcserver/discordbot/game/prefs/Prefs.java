package com.mcserver.discordbot.game.prefs;

import com.mcserver.discordbot.db.Database;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a player switched off for themselves in {@code /settings}. Everything is on until switched off, so only the
 * switched-off ones are stored. Read from any thread; a player who is not online counts as having everything on.
 */
public final class Prefs implements Listener {

    public static final String CHAT = "chat.public";
    public static final String PAY_ALERTS = "alerts.pay";
    public static final String AUCTION_ALERTS = "alerts.auction";
    public static final String ORDER_ALERTS = "alerts.order";
    public static final String SOUNDS = "alerts.sounds";
    public static final String TPA = "teleport.requests";
    public static final String PAYMENTS = "economy.payments";
    public static final String VEIN_MINER = "play.veinminer";

    public static final Set<String> ALL = Set.of(CHAT, PAY_ALERTS, AUCTION_ALERTS, ORDER_ALERTS, SOUNDS, TPA, PAYMENTS, VEIN_MINER);

    private static final Set<String> OFF = ConcurrentHashMap.newKeySet();
    private static Database db;

    public Prefs(Database database) {
        db = database;
    }

    public static boolean on(UUID player, String key) {
        return !OFF.contains(player + " " + key);
    }

    public static void set(UUID player, String key, boolean on) {
        if (on) OFF.remove(player + " " + key);
        else OFF.add(player + " " + key);
        Database to = db;
        if (to == null) return;
        to.async(() -> {
            if (on) to.update("DELETE FROM mc_player_prefs WHERE uuid = ? AND pref = ?", player.toString(), key);
            else to.update("INSERT OR IGNORE INTO mc_player_prefs(uuid, pref) VALUES (?,?)", player.toString(), key);
        });
    }

    /** A short sound with a notification, unless the player switched sounds off. Main thread. */
    public static void ding(Player player) {
        if (on(player.getUniqueId(), SOUNDS)) player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
    }

    public void load(UUID player) {
        db.async(() -> {
            for (String key : db.query("SELECT pref FROM mc_player_prefs WHERE uuid = ?", r -> r.getString(1), player.toString())) {
                OFF.add(player + " " + key);
            }
        });
    }

    /** After they were changed in the database. */
    public void reload(UUID player) {
        OFF.removeIf(k -> k.startsWith(player + " "));
        if (org.bukkit.Bukkit.getPlayer(player) != null) load(player);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        load(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        String start = event.getPlayer().getUniqueId() + " ";
        OFF.removeIf(k -> k.startsWith(start));
    }
}
