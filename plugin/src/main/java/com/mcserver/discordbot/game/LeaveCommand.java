package com.mcserver.discordbot.game;

import com.mcserver.discordbot.game.arena.ArenasModule;
import com.mcserver.discordbot.game.hub.HubModule;
import com.mcserver.discordbot.game.hunt.ManhuntModule;
import com.mcserver.discordbot.game.sheep.SheepModule;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.function.Predicate;

/** {@code /leave}, short {@code /l}: out of whatever the player is in, back to the lobby. */
final class LeaveCommand implements CommandExecutor {

    private final ArenasModule arenas;
    private final ManhuntModule hunt;
    private final SheepModule sheep;
    private final HubModule hub;
    private final WorldsModule worlds;
    private final Predicate<Player> inMatch;
    private final Predicate<String> running;

    LeaveCommand(ArenasModule arenas, ManhuntModule hunt, SheepModule sheep, HubModule hub, WorldsModule worlds, Predicate<Player> inMatch, Predicate<String> running) {
        this.arenas = arenas;
        this.hunt = hunt;
        this.sheep = sheep;
        this.hub = hub;
        this.worlds = worlds;
        this.inMatch = inMatch;
        this.running = running;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only a player can do this.");
            return true;
        }
        // Matches bring the player back to where they came from by themselves.
        if (inMatch.test(p)) {
            p.performCommand(arenas.playing(p) ? "arena leave" : "duel leave");
            return true;
        }
        if (running.test("sheep") && sheep.playing(p)) {
            p.performCommand("sheep leave");
            return true;
        }
        boolean waited = running.test("arenas") && arenas.waits(p);
        if (waited) {
            arenas.stopWaiting(p);
            Msg.ok(p, "You don't wait any more.");
        }
        if (running.test("manhunt") && (hunt.hunting(p) || hunt.waits(p))) p.performCommand("manhunt leave");
        if (running.test("hub") && hub.arrival() != null) {
            if (!hub.protects(p.getWorld()) || hub.onParkour(p.getUniqueId())) hub.leave(p);
            else if (!waited) Msg.info(p, "You are in the lobby.");
        } else if (running.test("worlds") && worlds.several()) worlds.goElsewhere(p);
        else if (!waited) Msg.info(p, "There is nothing to leave here.");
        return true;
    }
}
