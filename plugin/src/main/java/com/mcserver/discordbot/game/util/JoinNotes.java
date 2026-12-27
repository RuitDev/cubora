package com.mcserver.discordbot.game.util;

import com.mcserver.discordbot.game.login.LoginModule;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps arriving calm. What features have to tell somebody who just joined is gathered here and said once, in a single
 * line, when they have looked around. While somebody still has to log in it waits.
 */
public final class JoinNotes implements Listener {

    private static final int QUIET_SECONDS = 15;
    private static final int MOST = 3;

    private static final class Waiting {
        int seconds;
        final List<String> notes = new ArrayList<>();
    }

    private static final Map<UUID, Waiting> WAITING = new ConcurrentHashMap<>();

    public JoinNotes(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, JoinNotes::second, 20L, 20L);
    }

    /** Says a short note with the others once the player has settled in; right away if they have. Main thread. */
    public static void add(Player p, String note) {
        Waiting w = WAITING.get(p.getUniqueId());
        if (w == null) Msg.info(p, note);
        else w.notes.add(Msg.tr(p, note));
    }

    /** The line for these notes, or null when there is nothing to say. The first ones count. */
    static String line(List<String> notes) {
        return notes.isEmpty() ? null : String.join(" §8|§7 ", notes.subList(0, Math.min(MOST, notes.size())));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        WAITING.put(e.getPlayer().getUniqueId(), new Waiting());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        WAITING.remove(e.getPlayer().getUniqueId());
    }

    private static void second() {
        WAITING.forEach((id, w) -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || LoginModule.waiting(p) || ++w.seconds < QUIET_SECONDS) return;
            WAITING.remove(id);
            String line = line(w.notes);
            if (line != null) Msg.info(p, line);
        });
    }
}
