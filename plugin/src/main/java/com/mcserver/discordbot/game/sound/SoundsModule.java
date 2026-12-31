package com.mcserver.discordbot.game.sound;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import io.netty.channel.Channel;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The {@code sounds} module: hands players the resource pack with sounds the owner and friends recorded in the launcher,
 * {@code plugins/Cubora/sounds/pack.zip}. It travels through the Minecraft port (see {@link PackDoor}), so it works
 * wherever a player can join. Main thread only, except for what {@link PackDoor} reads.
 */
public final class SoundsModule implements Listener, CommandExecutor, TabCompleter {

    public static final String MANAGE = "cubora.sounds";

    /** Always the same, so that a changed pack takes the place of the one before. */
    private static final UUID ID = UUID.fromString("c0b0fa5e-50d5-4c0b-8a5e-5011d5c0b0fa");
    private static final Key DOOR = Key.key("cubora", "sounds");
    private static final String PROMPT = "This server has its own sounds. Do you want to hear them?";

    private final Plugin plugin;
    private final SettingsService settings;
    private final Path file;
    private volatile SoundPack pack;
    private final EarlyPack early = new EarlyPack(this::offer, this::undelivered);
    private volatile boolean on;
    private volatile boolean told;

    /** A sound that is played once the pack is loaded. */
    private record Cue(String event, long until) { }

    /**
     * Who still has the pack from before a recording made with {@code /sounds}. Loading a pack makes a game stand still for
     * a moment, so they get it when it shows a loading screen anyway, or when they ask for it.
     */
    private final java.util.Set<UUID> later = new java.util.HashSet<>();

    /** Who hears the live sound as soon as their game has loaded it, and until when that still makes sense. */
    private final java.util.Map<UUID, Cue> awaiting = new java.util.HashMap<>();
    private static final long LIVE_WAIT_MS = 60_000;
    private static final String LIVE = "cubora:live";
    /** Everything else a game says about a pack is its last word. */
    private static final java.util.Set<String> UNDERWAY = java.util.Set.of("ACCEPTED", "DOWNLOADED");

    /** Server worlds that have the twist "our sounds". With none, the sounds are heard everywhere. */
    private java.util.function.Supplier<java.util.Set<String>> only = java.util.Set::of;
    /** Who was given the pack. */
    private final java.util.Set<java.util.UUID> given = new java.util.HashSet<>();
    private org.bukkit.scheduler.BukkitTask watch;
    /** The worlds where the challenge "Be the sounds" is played now. */
    private java.util.function.Supplier<java.util.Set<String>> challenge = java.util.Set::of;
    private final SoundTurns turns;
    private final SoundWishes wishes;

    public void challenge(java.util.function.Supplier<java.util.Set<String>> worlds) {
        this.challenge = worlds;
    }

    public void only(java.util.function.Supplier<java.util.Set<String>> worlds) {
        this.only = worlds;
    }

    /** Gives and takes the pack as people go into and out of the worlds that have the sounds. */
    private void follow() {
        wishes.tick();
        if (pack == null) return;
        java.util.Set<String> where = only.get();
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean should = where.isEmpty() || where.contains(p.getWorld().getName());
            if (should && !later.contains(p.getUniqueId()) && !given.contains(p.getUniqueId())) give(p);
            else if (!should && given.remove(p.getUniqueId())) ServerCompat.removePack(p, ID);
        }
    }

    public SoundsModule(Plugin plugin, SettingsService settings) {
        this.plugin = plugin;
        this.settings = settings;
        this.file = plugin.getDataFolder().toPath().resolve("sounds").resolve("pack.zip");
        this.turns = new SoundTurns(plugin, settings, () -> challenge.get(), () -> pack == null ? java.util.Set.of() : pack.events(), this::sendForTurn);
        this.wishes = new SoundWishes(plugin, settings, () -> pack == null ? java.util.Set.of() : pack.events(), this::wished);
    }

    /** What listens to the game for the challenge. Registered together with this module. */
    public Listener turns() {
        return turns;
    }

    /** Reads the changed pack and gives it to everyone; {@code then} hears whose game loads it now. */
    private void sendForTurn(Consumer<java.util.Collection<UUID>> then) {
        SoundPack before = pack;
        java.util.Set<UUID> behind = java.util.Set.copyOf(later);
        load(problem -> {
            if (problem != null) plugin.getLogger().warning("The sound pack could not be read: " + problem);
            boolean changed = pack != null && (before == null || !pack.path().equals(before.path()));
            then.accept(problem != null ? List.of() : changed ? List.copyOf(given) : List.copyOf(behind));
        });
    }

    /** Somebody recorded a sound with /sounds. {@code maker} is null when they left meanwhile. */
    private void wished(Player maker, SoundNames.One sound) {
        String by = maker == null ? null : maker.getName();
        load(true, problem -> {
            if (problem != null || pack == null) {
                plugin.getLogger().warning("The recorded sound could not be used: " + (problem != null ? problem : "there is no sound pack"));
                if (maker != null) Msg.err(maker, "That recording could not be used. Try again.");
                return;
            }
            turns.listen();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!later.contains(p.getUniqueId())) continue;
                if (p.getName().equals(by)) {
                    com.mcserver.discordbot.game.gui.Dialogs.screen("Recorded: " + sound.name())
                            .text("Everyone gets it by itself at the next respawn, change of world or join. To hear it now, your game loads for a few seconds.")
                            .button("Hear it now", org.bukkit.Material.LIME_DYE, v -> loadNow(v, sound.event()))
                            .button("Record another one", org.bukkit.Material.JUKEBOX, wishes::menu)
                            .open(p);
                } else p.sendMessage(SoundWishes.hearNow(p, (by == null ? "Somebody" : by) + " made a new sound: " + sound.name() + ". Click to hear it."));
            }
        });
    }

    /** The changed pack for somebody who waits for it. {@code event} is played after, or null. False when they have it. */
    private boolean loadNow(Player p, String event) {
        if (!later.remove(p.getUniqueId())) return false;
        if (event != null) awaiting.put(p.getUniqueId(), new Cue(event, System.currentTimeMillis() + LIVE_WAIT_MS));
        give(p);
        return true;
    }

    @EventHandler
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent event) {
        soon(event.getPlayer());
    }

    @EventHandler
    public void onWorld(org.bukkit.event.player.PlayerChangedWorldEvent event) {
        soon(event.getPlayer());
    }

    private void soon(Player p) {
        if (!later.contains(p.getUniqueId())) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (on && p.isOnline()) loadNow(p, null);
        });
    }

    public void start() {
        try {
            openDoor();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This server does not let Cubora answer on the Minecraft port", e);
        }
        on = true;
        early.start(plugin);
        watch = Bukkit.getScheduler().runTaskTimer(plugin, this::follow, 20, 20);
        turns.start();
        load(problem -> {
            turns.listen();
            if (problem != null) plugin.getLogger().warning("The sound pack could not be read: " + problem);
        });
    }

    public void stop() {
        on = false;
        turns.stop();
        wishes.stop();
        later.clear();
        if (watch != null) watch.cancel();
        given.clear();
        awaiting.clear();
        early.stop();
        closeDoor();
        if (pack != null) for (Player p : Bukkit.getOnlinePlayers()) ServerCompat.removePack(p, ID);
        pack = null;
    }

    /** Reads the file again and gives it to everyone who is online. {@code then} hears what went wrong, or null. */
    private void load(Consumer<String> then) {
        load(false, then);
    }

    /** {@code quiet}: nobody's game loads it before it suits them. */
    private void load(boolean quiet, Consumer<String> then) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SoundPack fresh = null;
            String problem = null;
            try {
                fresh = SoundPack.read(file);
            } catch (IOException e) {
                problem = e.getMessage();
            }
            SoundPack found = fresh;
            String wrong = problem;
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
                if (!on) return;
                if (wrong == null) use(found, quiet);
                then.accept(wrong);
            });
        });
    }

    private void use(SoundPack fresh, boolean quiet) {
        SoundPack before = pack;
        pack = fresh;
        told = false;
        if (fresh == null) {
            later.clear();
            if (before != null) for (Player p : Bukkit.getOnlinePlayers()) ServerCompat.removePack(p, ID);
            return;
        }
        // The game stands still for a moment while it loads a pack, so nobody gets the same one twice.
        if (before != null && fresh.path().equals(before.path())) {
            if (!quiet) for (Player p : Bukkit.getOnlinePlayers()) loadNow(p, null);
            return;
        }
        if (quiet) {
            java.util.Set<String> where = only.get();
            for (Player p : Bukkit.getOnlinePlayers()) if (where.isEmpty() || where.contains(p.getWorld().getName())) later.add(p.getUniqueId());
            return;
        }
        later.clear();
        given.clear();
        for (Player p : Bukkit.getOnlinePlayers()) give(p);
    }

    private String address(SoundPack now, java.net.InetSocketAddress joined) {
        String elsewhere = settings.get("sounds.address").trim();
        return elsewhere.isEmpty() ? now.url(joined) : elsewhere;
    }

    /** What someone gets before they are in the world: only sounds that are heard everywhere. Any thread. */
    private EarlyPack.Offer offer(java.net.InetSocketAddress joined) {
        SoundPack now = pack;
        if (now == null || !on) return null;
        String url = address(now, joined);
        try {
            boolean everywhere = Bukkit.getScheduler().callSyncMethod(plugin, () -> only.get().isEmpty()).get(5, java.util.concurrent.TimeUnit.SECONDS);
            return url == null || !everywhere ? null : new EarlyPack.Offer(ID, url, now.sha1(), Msg.tr(null, PROMPT), settings.getBoolean("sounds.required"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | java.util.concurrent.CancellationException e) {
            return null; // it comes after joining
        }
    }

    private void give(Player p) {
        SoundPack now = pack;
        java.util.Set<String> where = only.get();
        if (now == null || !where.isEmpty() && !where.contains(p.getWorld().getName())) return;
        String url = address(now, p.getVirtualHost());
        if (url == null) return;
        given.add(p.getUniqueId());
        if (!ServerCompat.addPack(p, ID, url, now.sha1(), Msg.tr(p, PROMPT), settings.getBoolean("sounds.required")) && !told) {
            told = true;
            plugin.getLogger().warning("Before Minecraft 1.20.3 a player can only have one resource pack. This server already has one in server.properties, so its own sounds are not sent.");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        turns.joined(p);
        SoundPack now = pack;
        // Loading it again would make the game stand still in the world.
        if (now != null && early.had(p.getUniqueId(), now.sha1())) given.add(p.getUniqueId());
        else give(p);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        given.remove(event.getPlayer().getUniqueId());
        later.remove(event.getPlayer().getUniqueId());
        wishes.cancel(event.getPlayer());
        turns.left(event.getPlayer());
    }

    /**
     * Sends the changed pack and plays the sound said live in it. Who has to load the pack first hears it once that is
     * done. {@code then} hears the answer for the launcher.
     */
    private void live(Consumer<String> then) {
        SoundPack before = pack;
        java.util.Set<UUID> behind = java.util.Set.copyOf(later);
        load(problem -> {
            if (problem != null || pack == null) {
                then.accept("Cubora sounds failed: " + (problem != null ? problem : "there is nothing to play"));
                return;
            }
            boolean changed = before == null || !pack.path().equals(before.path());
            int count = 0;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!given.contains(p.getUniqueId())) continue;
                if (changed || behind.contains(p.getUniqueId())) awaiting.put(p.getUniqueId(), new Cue(LIVE, System.currentTimeMillis() + LIVE_WAIT_MS));
                else p.playSound(p.getLocation(), LIVE, 1f, 1f);
                count++;
            }
            then.accept("Cubora sounds done: " + count);
        });
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        if (ServerCompat.isPack(event, ID) && !UNDERWAY.contains(event.getStatus().name())) turns.loaded(event.getPlayer().getUniqueId());
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED && ServerCompat.isPack(event, ID)) {
            Cue cue = awaiting.remove(event.getPlayer().getUniqueId());
            if (cue != null && System.currentTimeMillis() < cue.until()) {
                event.getPlayer().playSound(event.getPlayer().getLocation(), cue.event(), 1f, 1f);
            }
        }
        if (told || pack == null || event.getStatus() != PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD || !ServerCompat.isPack(event, ID)) return;
        undelivered(event.getPlayer().getName());
    }

    /** Any thread. */
    private void undelivered(String name) {
        if (told) return;
        told = true;
        plugin.getLogger().warning("The game of " + name + " could not download the server's sounds. Behind a proxy such as Velocity, "
                + "put the pack on the web and set its address: /settings set sounds.address");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p && args.length == 1 && args[0].equalsIgnoreCase("open")) {
            if (!turns.open(p) && !wishes.open(p)) Msg.err(p, "It is not your turn.");
            return true;
        }
        if (sender instanceof Player p && args.length == 1 && args[0].equalsIgnoreCase("skip")) {
            if (!wishes.cancel(p) && !turns.skip(p, p.hasPermission(MANAGE))) Msg.err(p, "There is nothing to skip.");
            return true;
        }
        if (sender instanceof Player p && args.length == 1 && args[0].equalsIgnoreCase("load")) {
            if (!loadNow(p, null)) Msg.info(p, "You have the newest sounds already.");
            return true;
        }
        if (sender instanceof Player p && (args.length == 0 || args[0].equalsIgnoreCase("record"))) {
            SoundNames.One one = args.length > 1 ? wishes.names().byId(args[1].toLowerCase(java.util.Locale.ROOT)) : null;
            if (one != null) wishes.begin(p, one);
            else wishes.menu(p);
            return true;
        }
        if (!sender.hasPermission(MANAGE)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        if (args.length == 0) {
            SoundPack now = pack;
            if (now == null) Msg.info(sender, "There are no recorded sounds yet. Record them in the Cubora launcher, on its Sounds page.");
            else Msg.info(sender, "Players get your sounds when they join (" + now.kilobytes() + " KB). /sounds reload sends a changed pack.");
        } else if (!(sender instanceof Player) && args.length >= 2 && args[1].matches("[0-9]{1,9}")) {
            int number = Integer.parseInt(args[1]); // what the launcher says during the challenge, see SoundTurns
            if (SoundWishes.is(number)) switch (args[0]) {
                case "link" -> wishes.linked(number, args.length > 2 ? args[2] : "");
                case "made" -> wishes.made(number);
                case "pass" -> wishes.passed(number, args.length > 2 && args[2].equals("off"));
                default -> { }
            }
            else switch (args[0]) {
                case "turn" -> turns.answered(number, args.length > 2 && args[2].equals("web"));
                case "link" -> turns.linked(number, args.length > 2 ? args[2] : "");
                case "made" -> turns.made(number);
                case "pass" -> turns.passed(number);
                default -> { }
            }
        } else if (args[0].equalsIgnoreCase("reload")) {
            // The launcher reads these two lines, so they stay as they are in every language.
            load(problem -> sender.sendMessage(problem == null ? "Cubora sounds done: " + (pack == null ? "none" : pack.kilobytes() + " KB") : "Cubora sounds failed: " + problem));
        } else if (args[0].equalsIgnoreCase("live")) {
            live(sender::sendMessage); // the launcher's "say something now"; it reads the answer
        } else {
            Msg.info(sender, "Usage: /sounds [record|load|open|skip|reload]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("record")) {
            return wishes.names().all().stream().map(SoundNames.One::id).filter(id -> id.startsWith(args[1].toLowerCase(java.util.Locale.ROOT))).toList();
        }
        return args.length == 1 ? (sender.hasPermission(MANAGE) ? List.of("record", "load", "open", "skip", "reload") : List.of("record", "load", "open", "skip")).stream().filter(s -> s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))).toList() : List.of();
    }

    // ---- Paper has this in the server, but not in its API

    private void openDoor() throws ReflectiveOperationException {
        Class<?> listener = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        Object door = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[] {listener}, (self, method, arguments) -> switch (method.getName()) {
            case "afterInitChannel" -> {
                ((Channel) arguments[0]).pipeline().addFirst("cubora-sounds", new PackDoor(() -> pack));
                yield null;
            }
            case "equals" -> self == arguments[0];
            case "hashCode" -> System.identityHashCode(self);
            default -> "Cubora sounds";
        });
        holder().getMethod("addListener", Key.class, listener).invoke(null, DOOR, door);
    }

    private void closeDoor() {
        try {
            holder().getMethod("removeListener", Key.class).invoke(null, DOOR);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning("The door for sounds stays open until the next restart: " + e.getMessage());
        }
    }

    private static Class<?> holder() throws ClassNotFoundException {
        return Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder");
    }
}
