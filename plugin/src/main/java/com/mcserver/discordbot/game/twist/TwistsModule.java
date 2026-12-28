package com.mcserver.discordbot.game.twist;

import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * The {@code twists} module, which players know as challenges: runs what was ticked for a world, or draws one from time
 * to time. Nothing happens by itself: people who come in read what is waiting, and somebody starts it with
 * {@code /challenge start} or a click. The choice itself is a rule of the world, kept by {@link WorldsModule}. Main
 * thread only.
 */
public final class TwistsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String USE = "cubora.twist";
    public static final String ADMIN = "cubora.twist.admin";

    /** Registers a listener that does not hear events of worlds for which the test is true. */
    public interface Gate {
        void register(Listener listener, Predicate<String> deaf);
    }

    /** A twist that runs in a world. */
    private static final class Show {
        final WorldsModule.Ground ground;
        /** Drawn by chance, and replaced by another after a while. */
        final boolean random;
        final Twist.Info info;
        final Twist twist;
        /** Who was told to {@link Twist#enter}. */
        final Set<UUID> inside = new HashSet<>();
        Stage stage;
        int seconds;
        boolean on = true;

        Show(WorldsModule.Ground ground, boolean random, Twist.Info info) {
            this.ground = ground;
            this.random = random;
            this.info = info;
            this.twist = info.maker().get();
        }
    }

    private enum Phase { WAITING, ON }

    /** What goes on in one world: a challenge waits there or runs. Forgotten when the server stops. */
    private static final class Game {
        final WorldsModule.Ground ground;
        Phase phase = Phase.WAITING;
        String choice;
        int clock;
        /** Seconds nobody has been there. */
        int empty;
        boolean died;
        /** Who has read what waits here. */
        final Set<UUID> told = new HashSet<>();

        Game(WorldsModule.Ground ground, String choice) {
            this.ground = ground;
            this.choice = choice;
        }
    }

    private static final int EMPTY_SECONDS = 5 * 60;
    /** Seconds between two reminders above the hotbar while a challenge waits. */
    private static final int REMIND = 20;
    private static final int MORNING = 1000;
    private static final int EVENING = 11500;

    private final Map<String, Game> games = new HashMap<>();
    private final Plugin plugin;
    private final SettingsService settings;
    private final WorldsModule worlds;
    private final Gate gate;
    private final ChallengeMenu menu;
    private final Map<String, Show> shows = new HashMap<>();
    private BukkitTask clock;
    private java.util.function.BooleanSupplier hunting = () -> false;

    public TwistsModule(Plugin plugin, SettingsService settings, WorldsModule worlds, Gate gate) {
        this.plugin = plugin;
        this.settings = settings;
        this.worlds = worlds;
        this.menu = new ChallengeMenu(this, worlds);
        this.gate = gate;
    }

    /** @param running whether a round of Manhunt is played, whose world has its challenge exactly that long */
    public void manhunt(java.util.function.BooleanSupplier running) {
        hunting = running;
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        for (Show s : List.copyOf(shows.values())) end(s);
        games.clear();
    }

    // ---- waiting and starting

    /** A challenge that is played, not only sounds that are heard. */
    private static boolean playable(String choice) {
        return choice.equals(Twists.RANDOM) || Twists.picked(choice).stream().anyMatch(id -> !id.equals(Twists.VOICES));
    }

    boolean on(String world) {
        Game g = games.get(world);
        return g != null && g.phase == Phase.ON;
    }

    /** The server worlds in which this challenge runs now. */
    public Set<String> playing(String id) {
        Set<String> out = new HashSet<>();
        for (Show s : shows.values()) if (s.on && s.info.id().equals(id)) out.addAll(s.ground.worlds());
        return out;
    }

    private Stage stage(WorldsModule.Ground ground) {
        return new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> true, why -> { });
    }

    boolean mayStart(CommandSender who) {
        return who.hasPermission(ADMIN) || who.hasPermission(USE) && settings.getBoolean("twists.swap-anyone");
    }

    /** Why this choice can't be started in this world now, or null. */
    private String problem(WorldsModule.Ground ground, String choice) {
        if (ground.equals(worlds.manhunt())) return "The challenge in this world begins with the Manhunt.";
        int here = stage(ground).players().size();
        if (here == 0) return "Somebody has to be in that world, in survival mode.";
        for (String id : Twists.picked(choice)) {
            Twist.Info t = Twists.find(id);
            if (t != null && !t.works()) return t.name() + " needs Minecraft " + t.since() + " or newer.";
            if (t != null && t.players() > here) return t.name() + " needs at least " + t.players() + " players in this world.";
        }
        return null;
    }

    private void waiting(Game g) {
        Stage stage = stage(g.ground);
        List<Player> here = stage.everyone();
        if (here.isEmpty()) return;
        if (worlds.chaos(g.ground.id())) day(g);
        g.clock++;
        for (Player p : here) {
            if (p.getUniqueId().equals(chooser)) g.told.add(chooser); // they chose it, no need to read it again
            else if (g.told.add(p.getUniqueId())) invite(p, g);
            else if (g.clock % REMIND < 4) stage.hint(p, "§eChallenge: " + Twists.label(g.choice) + " §7· /challenge start");
        }
    }

    /** Says what waits here and how to begin. */
    private void invite(Player p, Game g) {
        Stage stage = stage(g.ground);
        if (mayStart(p)) stage.button(p, "Challenge: §f" + Twists.label(g.choice), "[Start]", "/challenge start");
        else Msg.info(p, "Challenge: §f" + Twists.label(g.choice) + "§7. It starts soon.");
    }

    /** Makes it morning if it is getting dark. */
    private static void day(Game g) {
        for (String name : g.ground.worlds()) {
            org.bukkit.World w = Bukkit.getWorld(name);
            if (w != null && w.getEnvironment() == org.bukkit.World.Environment.NORMAL && w.getTime() > EVENING) w.setTime(MORNING);
        }
    }

    /** Null when it runs now, or the reason why not. */
    private String begin(Game g) {
        if (g.phase != Phase.WAITING) return "The challenge is running already. /challenge stop ends it.";
        String no = problem(g.ground, g.choice);
        if (no != null) return no;
        g.phase = Phase.ON;
        g.empty = 0;
        g.died = false;
        Stage stage = stage(g.ground);
        if (worlds.chaos(g.ground.id())) {
            for (String name : g.ground.worlds()) {
                org.bukkit.World w = Bukkit.getWorld(name);
                if (w != null && w.getEnvironment() == org.bukkit.World.Environment.NORMAL) w.setTime(MORNING);
            }
            for (Player p : stage.players()) { // a fair start
                org.bukkit.attribute.AttributeInstance most = p.getAttribute(com.mcserver.discordbot.compat.ServerCompat.maxHealth());
                p.setHealth(most == null ? 20 : most.getValue());
                p.setFoodLevel(20);
            }
        }
        second(); // no waiting for the next tick of the clock
        return null;
    }

    /** Everything is as usual again until somebody starts it anew. */
    private void over(Game g, String why) {
        g.phase = Phase.WAITING;
        g.clock = 0;
        for (Show s : List.copyOf(shows.values())) if (s.ground.equals(g.ground) && !s.info.id().equals(Twists.VOICES)) end(s);
        Stage stage = stage(g.ground);
        for (Player p : stage.everyone()) {
            Msg.info(p, why);
            stage.title(p, "§aThe challenge is over", "§7" + Twists.label(g.choice));
            if (mayStart(p)) stage.button(p, "Another round?", "[Start again]", "/challenge start");
            g.told.add(p.getUniqueId());
        }
    }

    /** The first death of a round at night is followed by a new day, so nobody comes back empty-handed into the dark. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        for (Game g : games.values()) {
            if (g.phase != Phase.ON || g.died || !worlds.chaos(g.ground.id()) || !g.ground.worlds().contains(e.getPlayer().getWorld().getName())) continue;
            g.died = true;
            day(g);
        }
    }

    // ---- running

    private void second() {
        Map<WorldsModule.Ground, String> wanted = worlds.twisted();
        games.values().removeIf(g -> !wanted.containsKey(g.ground) || !playable(wanted.get(g.ground)));
        for (Show s : List.copyOf(shows.values())) { // stopped, changed, removed or a new map
            if (!wants(wanted.get(s.ground), s) || !on(s.ground.id()) && !s.info.id().equals(Twists.VOICES)) end(s);
        }
        wanted.forEach((ground, choice) -> {
            if (Twists.picked(choice).contains(Twists.VOICES)) run(ground, Twists.VOICES); // hearing your own sounds needs no start
            if (!playable(choice)) return;
            Game g = games.computeIfAbsent(ground.id(), k -> new Game(ground, choice));
            if (!g.choice.equals(choice)) {
                g.choice = choice;
                g.told.clear();
            }
            g.told.removeIf(u -> Bukkit.getPlayer(u) == null || !ground.worlds().contains(Bukkit.getPlayer(u).getWorld().getName()));
            if (ground.equals(worlds.manhunt())) { // begins and ends with the hunt
                boolean hunt = hunting.getAsBoolean();
                if (!hunt && g.phase == Phase.ON) {
                    for (Show s : List.copyOf(shows.values())) if (s.ground.equals(ground) && !s.info.id().equals(Twists.VOICES)) end(s);
                }
                g.phase = hunt ? Phase.ON : Phase.WAITING;
                if (!hunt) return;
            }
            switch (g.phase) {
                case WAITING -> waiting(g);
                case ON -> {
                    g.empty = stage(ground).everyone().isEmpty() ? g.empty + 1 : 0;
                    if (g.empty >= EMPTY_SECONDS) over(g, "Nobody was here any more.");
                    else if (choice.equals(Twists.RANDOM)) run(ground, null);
                    else for (String id : Twists.picked(choice)) if (!id.equals(Twists.VOICES)) run(ground, id);
                }
            }
        });
    }

    private static boolean wants(String choice, Show s) {
        if (choice == null) return false;
        return s.random ? choice.equals(Twists.RANDOM) : Twists.picked(choice).contains(s.info.id());
    }

    private static String key(String world, String twist) {
        return world + "/" + twist;
    }

    /** One second of one twist in a world; {@code id} is null for the drawn one. */
    private void run(WorldsModule.Ground ground, String id) {
        Show s = shows.get(key(ground.id(), id == null ? Twists.RANDOM : id));
        if (s == null) s = begin(ground, id, null);
        if (s == null) return;
        meet(s);
        int minutes = (int) settings.getInt("twists.random-minutes");
        if (!s.inside.isEmpty()) s.seconds++; // nobody misses a twist
        if (s.random && minutes > 0 && s.seconds >= minutes * 60) {
            end(s);
            s = begin(ground, null, s.info);
            if (s == null) return;
            meet(s);
        }
        safely(s, s.twist::second);
    }

    /** One broken twist must not stop the others, or fill the log every second. */
    private void safely(Show s, Runnable what) {
        if (!s.on) return;
        try {
            what.run();
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "The twist " + s.info.id() + " failed and is stopped in " + s.ground.name() + " until it is chosen again.", e);
            s.on = false;
            HandlerList.unregisterAll(s.twist);
        }
    }

    private Show begin(WorldsModule.Ground ground, String id, Twist.Info last) {
        Twist.Info info = id == null ? Twists.draw(Twists.here(), last, stage(ground).players().size(), ThreadLocalRandom.current()) : Twists.find(id);
        if (info == null || !info.works()) return null; // made with a newer version
        Show s = new Show(ground, id == null, info);
        s.stage = new Stage(plugin, settings, ground.worlds(), worlds::settled, () -> s.on, why -> {
            Game g = games.get(ground.id());
            if (g != null && g.phase == Phase.ON) over(g, why);
        });
        s.twist.stage = s.stage;
        shows.put(key(ground.id(), id == null ? Twists.RANDOM : id), s);
        gate.register(s.twist, world -> !s.stage.has(world));
        safely(s, s.twist::start);
        return s;
    }

    private void end(Show s) {
        shows.remove(key(s.ground.id(), s.random ? Twists.RANDOM : s.info.id()));
        for (UUID u : List.copyOf(s.inside)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) out(s, p);
        }
        try {
            s.twist.stop();
        } catch (RuntimeException e) {
            plugin.getLogger().warning("The twist " + s.info.id() + " did not end cleanly: " + e);
        }
        s.on = false;
        HandlerList.unregisterAll(s.twist);
    }

    /** Welcomes who came and says goodbye to who left. */
    private void meet(Show s) {
        for (Player p : s.stage.everyone()) {
            if (!s.inside.add(p.getUniqueId())) continue;
            p.showTitle(Title.title(text(p, "§d" + s.info.name()), net.kyori.adventure.text.Component.empty()));
            Msg.info(p, s.info.about());
            safely(s, () -> s.twist.enter(p));
        }
        for (UUID u : List.copyOf(s.inside)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) s.inside.remove(u);
            else if (!s.stage.has(p.getWorld().getName())) out(s, p);
        }
    }

    private static net.kyori.adventure.text.Component text(Player p, String line) {
        return LegacyComponentSerializer.legacySection().deserialize(Msg.tr(p, line));
    }

    /** Also for a twist that failed: what it did to a player has to be undone. */
    private void out(Show s, Player p) {
        if (!s.inside.remove(p.getUniqueId())) return;
        try {
            s.twist.leave(p);
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("The twist " + s.info.id() + " could not let go of " + p.getName() + ": " + e);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent e) {
        for (Show s : List.copyOf(shows.values())) if (!s.stage.has(e.getPlayer().getWorld().getName())) out(s, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        for (Show s : List.copyOf(shows.values())) out(s, e.getPlayer());
    }

    // ---- /twist

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        boolean staff = sender.hasPermission(ADMIN);
        if (sub.equals("list")) {
            for (Twist.Info t : Twists.ALL) Msg.info(sender, "§f" + t.id() + "§7: " + t.about() + (t.works() ? "" : " §8(" + t.since() + "+)"));
            return true;
        }
        if (sub.equals("start") || sub.equals("stop")) {
            String world = staff && args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : worldFor(sender);
            Game g = world == null ? null : games.get(world);
            if (!mayStart(sender)) Msg.err(sender, "Only staff can start and stop this.");
            else if (g == null) Msg.err(sender, "No challenge is chosen in this world." + (staff ? " /challenge opens the list." : ""));
            else if (sub.equals("start")) {
                String no = begin(g);
                if (no != null) Msg.err(sender, no);
                else if (!(sender instanceof Player)) Msg.ok(sender, "The challenge begins.");
            } else if (g.phase == Phase.WAITING) Msg.err(sender, "No challenge is running.");
            else {
                over(g, sender.getName() + " stopped the challenge.");
                if (!(sender instanceof Player)) Msg.ok(sender, "The challenge is over.");
            }
            return true;
        }
        if (sub.equals("add") || sub.equals("remove")) {
            String world = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : worldFor(sender);
            Twist.Info twist = args.length > 1 ? Twists.find(args[1]) : null;
            if (!staff) Msg.err(sender, "You don't have permission.");
            else if (twist == null) Msg.err(sender, "Usage: /challenge add|remove <challenge> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else {
                String now = worlds.choice(world);
                if (Twists.picked(now).contains(twist.id()) == sub.equals("add")) Msg.info(sender, "Nothing to change.");
                else worlds.twist(sender, world, Twists.toggle(now, twist.id()));
            }
            return true;
        }
        if (sub.equals("set") || sub.equals("roll")) {
            if (!staff) {
                Msg.err(sender, "You don't have permission.");
                return true;
            }
            int at = sub.equals("set") ? 2 : 1;
            String world = args.length > at ? args[at].toLowerCase(Locale.ROOT) : worldFor(sender);
            if (args.length < at) Msg.err(sender, "Usage: /challenge set <challenge,challenge|random|off> [world]");
            else if (world == null) Msg.err(sender, "Name a world too. See /worlds list.");
            else if (sub.equals("set")) worlds.twist(sender, world, args[1]);
            else roll(sender, world);
            return true;
        }
        if (sender instanceof Player p) {
            menu.open(p);
            return true;
        }
        if (games.isEmpty()) Msg.info(sender, "No world has a challenge right now.");
        for (Game g : games.values()) Msg.info(sender, "§f" + g.ground.name() + "§7: " + Twists.label(g.choice) + (g.phase == Phase.WAITING ? ", waiting for /challenge start" : ", running"));
        if (staff) Msg.info(sender, "Staff: /challenge start|stop | add|remove <challenge> [world] | set <random|off> [world] | roll [world] | list. /worlds create fun makes a world for it.");
        return true;
    }

    /** The world someone means who names none: where they stand, or the only one with a twist. */
    private String worldFor(CommandSender sender) {
        if (sender instanceof Player p && worlds.ids().contains(worlds.at(p))) return worlds.at(p);
        List<String> with = List.copyOf(games.keySet());
        return with.size() == 1 ? with.get(0) : null;
    }

    private void roll(CommandSender by, String world) {
        Show s = shows.get(key(world, Twists.RANDOM));
        if (s == null) {
            Msg.err(by, "No random challenge is running there. /challenge set random " + world + " and /challenge start begin one.");
            return;
        }
        end(s);
        Show now = begin(s.ground, null, s.info);
        if (now == null) return;
        meet(now);
        Msg.ok(by, "The new challenge: " + now.info.name() + ".");
    }

    // ---- choosing on the way in

    /** Whoever comes into a Challenges world where nothing runs is asked what to play there. */
    private void offer(Player p) {
        String world = worlds.at(p);
        if (!settings.getBoolean("twists.pick-on-join") || !worlds.chaos(world) || !mayPick(p, world) || on(world) || !Twists.picked(worlds.choice(world)).isEmpty()) return;
        if (Bukkit.getOnlinePlayers().stream().anyMatch(other -> other != p && world.equals(worlds.at(other)))) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (clock != null && p.isOnline() && world.equals(worlds.at(p)) && mayPick(p, world)) menu.open(p);
        }, 10);
    }

    boolean mayPick(Player p, String world) {
        return p.hasPermission(ADMIN) || mayStart(p) && worlds.chaos(world);
    }

    // ---- what the screens ask

    /** The worlds whose challenge this player can see or change. */
    List<String> open(Player p) {
        return worlds.ids().stream().filter(id -> mayPick(p, id) || games.containsKey(id)).toList();
    }

    String nameOf(String world) {
        for (var v : worlds.views()) if (v.id().equals(world)) return v.name();
        return world;
    }

    /** Null when it runs now, or the reason why not. */
    String start(Player p, String world) {
        if (!mayStart(p)) return "Only staff can start and stop this.";
        Game g = games.get(world);
        return g == null ? "Pick a challenge first." : begin(g);
    }

    void stop(Player p, String world) {
        Game g = games.get(world);
        if (mayStart(p) && g != null && g.phase == Phase.ON) over(g, p.getName() + " stopped the challenge.");
    }

    /** Who picks on the screen right now. */
    private UUID chooser;

    /** Chooses for a world. A running challenge is switched right away, if what comes can be played. @return why not, or null */
    String change(Player p, String world, String next) {
        if (!mayPick(p, world)) return "Only staff can change the challenge here.";
        Game g = games.get(world);
        boolean running = g != null && g.phase == Phase.ON && !g.ground.equals(worlds.manhunt());
        if (running && playable(next)) {
            String no = problem(g.ground, next);
            if (no != null) return no;
        } else if (running) over(g, p.getName() + " stopped the challenge.");
        String no = worlds.twist(world, next, p.getName());
        if (no != null) return no;
        chooser = p.getUniqueId();
        second(); // so that the screen can offer Start at once
        chooser = null;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArrive(PlayerChangedWorldEvent e) {
        offer(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        offer(e.getPlayer());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return args.length == 1 ? Lookup.matching(List.of("list", "start", "stop"), args) : List.of();
        if (args.length == 1) return Lookup.matching(List.of("list", "start", "stop", "add", "remove", "set", "roll"), args);
        if (args.length == 2 && (args[0].equalsIgnoreCase("add") || args[0].equalsIgnoreCase("remove"))) return Lookup.matching(Twists.here().stream().map(Twist.Info::id).toList(), args);
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) return Lookup.matching(Twists.choicesHere(), args);
        if (args.length == 3 && !args[0].equalsIgnoreCase("roll") && !args[0].equalsIgnoreCase("list") || args.length == 2 && List.of("roll", "start", "stop").contains(args[0].toLowerCase(Locale.ROOT))) return Lookup.matching(worlds.ids(), args);
        return List.of();
    }
}
