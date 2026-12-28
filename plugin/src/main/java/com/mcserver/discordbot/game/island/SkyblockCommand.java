package com.mcserver.discordbot.game.island;

import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Predicate;

/** {@code /skyblock}: straight to your island, or to One Block on a server that has only that. Main thread only. */
public final class SkyblockCommand implements CommandExecutor, TabCompleter {

    public static final String USE = "cubora.skyblock";

    private final WorldsModule worlds;
    private final IslandsModule islands;
    private final Predicate<String> running;

    /** @param running whether a module runs */
    public SkyblockCommand(WorldsModule worlds, IslandsModule islands, Predicate<String> running) {
        this.worlds = worlds;
        this.islands = islands;
        this.running = running;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can do this.");
            return true;
        }
        if (!p.hasPermission(USE)) Msg.err(p, "You don't have permission.");
        else if (running.test("islands") && islands.ready() && p.hasPermission(IslandsModule.USE)) islands.visitOwn(p);
        else if (running.test("worlds") && running.test("oneblock") && !worlds.oneBlock().isEmpty()) worlds.go(p, worlds.oneBlock().get(0).id());
        else {
            Msg.err(p, "Skyblock is not set up here yet.");
            if (p.hasPermission(WorldsModule.ADMIN)) Msg.info(p, "/worlds create skyblock");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
