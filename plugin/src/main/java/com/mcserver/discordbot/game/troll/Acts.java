package com.mcserver.discordbot.game.troll;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/** What runs on pranked players right now: one thing each, which always cleans up after itself. Main thread only. */
final class Acts {

    private record Act(BukkitTask task, Runnable undo) { }

    private final Plugin plugin;
    private final Predicate<Player> leave;
    private final Map<UUID, Act> running = new HashMap<>();

    /** @param leave whether a player must be left alone from now on */
    Acts(Plugin plugin, Predicate<Player> leave) {
        this.plugin = plugin;
        this.leave = leave;
    }

    /**
     * Does {@code step} every so many ticks, with the number of times it was done before. Ends after {@code times}, when
     * the player leaves or has to be left alone, or with {@link #end}; {@code undo} runs in every case.
     */
    void run(Player p, int every, int times, IntConsumer step, Runnable undo) {
        UUID id = p.getUniqueId();
        end(id);
        int[] done = {0};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || p.isDead() || done[0] >= times || leave.test(p)) end(id);
            else step.accept(done[0]++);
        }, 0, every);
        running.put(id, new Act(task, undo));
    }

    void end(UUID id) {
        Act act = running.remove(id);
        if (act == null) return;
        act.task().cancel();
        act.undo().run();
    }

    void endAll() {
        for (UUID id : List.copyOf(running.keySet())) end(id);
    }
}
