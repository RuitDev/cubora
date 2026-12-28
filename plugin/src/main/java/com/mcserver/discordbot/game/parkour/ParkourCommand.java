package com.mcserver.discordbot.game.parkour;

import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.hub.HubModule;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * {@code /parkour}: the endless parkour, alone or as a race against a friend. It leads to the {@link ParkourWorld} when
 * there is one. Otherwise the course is the hub's; this only takes the players there with {@code /hub} and
 * {@code /hub parkour} and counts their landings. Main thread.
 */
public final class ParkourCommand implements CommandExecutor, TabCompleter {

    private static final class Racer {
        final UUID id;
        final String name;
        int jumps;
        long last = Long.MIN_VALUE;

        Racer(Player p) {
            this.id = p.getUniqueId();
            this.name = p.getName();
        }
    }

    private final Plugin plugin;
    private final SettingsService settings;
    private final HubModule hub;
    private final ParkourWorld world;
    private final BooleanSupplier hubRuns;
    private final java.util.function.Predicate<Player> courses;
    private final BooleanSupplier hasCourses;
    private final AskLimits<UUID> asks = new AskLimits<>(60_000, 60_000);
    private final List<List<Racer>> races = new ArrayList<>();
    private BukkitTask clock;

    /** @param hubRuns whether the module of the hub is on @param courses takes a player to the ready-made courses; false when there are none or they are there */
    public ParkourCommand(java.util.function.Predicate<Player> courses, BooleanSupplier hasCourses, Plugin plugin, SettingsService settings, HubModule hub, ParkourWorld world, BooleanSupplier hubRuns) {
        this.courses = courses;
        this.hasCourses = hasCourses;
        this.world = world;
        this.hubRuns = hubRuns;
        this.plugin = plugin;
        this.settings = settings;
        this.hub = hub;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can do the parkour.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String name = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "" -> {
                if (!courses.test(p)) go(p);
            }
            case "endless" -> go(p);
            case "invite", "race" -> {
                if (name.isEmpty() && world.in(p)) world.ask(p);
                else invite(p, name);
            }
            case "accept" -> accept(p, name);
            case "deny" -> {
                Player other = Bukkit.getPlayerExact(name);
                if (other != null) asks.decline(p.getUniqueId(), other.getUniqueId());
                Msg.ok(p, "Declined.");
            }
            default -> Msg.info(p, "/parkour | endless | race <player> | accept <player> | deny <player>");
        }
        return true;
    }

    /** To the hub if they are elsewhere, then onto the start. The hub says why not when it can't. */
    private void go(Player p) {
        if (world.in(p)) {
            Msg.info(p, "You are on the parkour already.");
            return;
        }
        if (world.open()) {
            world.enter(p);
            return;
        }
        if (!open()) {
            Msg.err(p, "There is no parkour on this server right now.");
            return;
        }
        if (hub.onParkour(p.getUniqueId())) {
            Msg.info(p, "You are on the parkour already.");
            return;
        }
        if (p.getWorld().getName().equals(ModeWorlds.hub())) {
            p.performCommand("hub parkour");
            return;
        }
        p.performCommand("hub");
        arrive(p, 0);
    }

    /** Whether there is a parkour to go to. */
    public boolean open() {
        return hasCourses.getAsBoolean() || world.open() || hubRuns.getAsBoolean() && hub.arrival() != null && settings.getBoolean("hub.parkour");
    }

    /** The way to the hub can take a few seconds. */
    private void arrive(Player p, int tries) {
        if (!p.isOnline()) return;
        if (p.getWorld().getName().equals(ModeWorlds.hub())) p.performCommand("hub parkour");
        else if (tries < 20) Bukkit.getScheduler().runTaskLater(plugin, () -> arrive(p, tries + 1), 10);
    }

    private void invite(Player p, String name) {
        Player other = Bukkit.getPlayerExact(name);
        if (!settings.getBoolean("hub.parkour-invite")) Msg.err(p, "Parkour races are switched off.");
        else if (other == null || other == p || !p.canSee(other)) Msg.err(p, "Usage: /parkour race <online player>");
        else {
            String no = AskLimits.refusal(asks.offer(p.getUniqueId(), other.getUniqueId(), p.getUniqueId()), other.getName());
            if (no != null) {
                Msg.err(p, no);
                return;
            }
            Msg.ok(p, "Asked " + other.getName() + ". They have a minute to answer.");
            Msg.info(other, p.getName() + " invites you to a parkour race.");
            Clickable.answer(other, "/parkour accept " + p.getName(), "/parkour deny " + p.getName());
        }
    }

    private void accept(Player p, String name) {
        Player other = Bukkit.getPlayerExact(name);
        if (other == null || !settings.getBoolean("hub.parkour-invite") || !asks.take(p.getUniqueId(), other.getUniqueId())) {
            Msg.err(p, "You have no open invitation from that player.");
            return;
        }
        List<Player> both = List.of(other, p);
        if (world.open()) {
            for (Player one : both) {
                Msg.info(one, "The race starts as soon as both of you are on the parkour.");
                if (!world.in(one)) world.enter(one);
            }
            race(both, 0);
            return;
        }
        for (Player one : both) Msg.info(one, "The race starts in 3 seconds.");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!both.stream().allMatch(Player::isOnline)) return;
            for (Player one : both) {
                if (!hub.onParkour(one.getUniqueId())) go(one);
            }
            start(both, 0);
        }, 60);
    }

    /** Waits until both have arrived in the parkour world. */
    private void race(List<Player> both, int tries) {
        if (!both.stream().allMatch(Player::isOnline)) return;
        String no = world.race(both.get(0), both.get(1));
        if (no == null) return;
        if (tries < 40) Bukkit.getScheduler().runTaskLater(plugin, () -> race(both, tries + 1), 10);
        else for (Player one : both) Msg.err(one, "The race could not start: " + no);
    }

    private void start(List<Player> both, int tries) {
        if (!both.stream().allMatch(Player::isOnline)) return;
        if (!both.stream().allMatch(one -> hub.onParkour(one.getUniqueId()))) {
            if (tries < 20) Bukkit.getScheduler().runTaskLater(plugin, () -> start(both, tries + 1), 10);
            else for (Player one : both) Msg.err(one, "The race could not start, because not both are on the parkour.");
            return;
        }
        races.add(both.stream().map(Racer::new).toList());
        if (clock == null) clock = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    private void tick() {
        races.removeIf(this::over);
        if (races.isEmpty()) stop();
    }

    private boolean over(List<Racer> race) {
        int target = (int) settings.getInt("hub.parkour-race-jumps");
        for (Racer r : race) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !hub.onParkour(r.id)) {
                Racer other = race.get(0) == r ? race.get(1) : race.get(0);
                say(race, other.name + " wins the race: " + r.name + " is off the course. " + other.jumps + " to " + r.jumps + " jumps.");
                return true;
            }
            // Every new block stood on is a jump; the start block is not one.
            if (!((Entity) p).isOnGround()) continue;
            Location at = p.getLocation();
            long block = at.clone().subtract(0, 0.5, 0).getBlock().getLocation().hashCode();
            if (block == r.last) continue;
            if (r.last != Long.MIN_VALUE) r.jumps++;
            r.last = block;
            if (target > 0 && r.jumps >= target) {
                say(race, r.name + " wins the race with " + r.jumps + " jumps!");
                return true;
            }
        }
        for (Racer r : race) {
            Player p = Bukkit.getPlayer(r.id);
            Racer other = race.get(0) == r ? race.get(1) : race.get(0);
            // A little after the hub's own line, which it sends when somebody lands.
            if (p != null) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§b§l" + r.jumps + " §7| " + other.name + " §f" + other.jumps));
        }
        return false;
    }

    private void say(List<Racer> race, String text) {
        for (Racer r : race) {
            Player p = Bukkit.getPlayer(r.id);
            if (p != null) Msg.ok(p, text);
        }
    }

    private void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        races.clear();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return Lookup.matching(List.of("race", "accept", "deny"), args);
        return args.length == 2 && sender instanceof Player p ? Lookup.matching(Lookup.visibleTo(p), args) : List.of();
    }
}
