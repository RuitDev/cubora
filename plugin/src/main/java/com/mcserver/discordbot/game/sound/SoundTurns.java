package com.mcserver.discordbot.game.sound;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.weather.LightningStrikeEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The challenge "Be the sounds". The first time one of the sounds is heard that nobody has recorded yet, everything
 * stands still, one player is drawn, records it, everybody's game loads the new sound, and the game goes on.
 *
 * <p>Recording happens outside the game: in the launcher on the computer that runs the server, or on a web page for
 * everyone else. The launcher follows along in the console, where it reads the lines of {@link #say}, and answers with
 * {@code /sounds turn|link|made|pass} (launcher/src/main/core/sound-turns.js). Without the launcher nothing starts.
 * Main thread only.
 */
final class SoundTurns implements Listener {

    private enum Phase { PLAYING, ASKING, DRAWING, RECORDING, LOADING, GOING }

    /** Where someone can record. */
    private enum Way { LAUNCHER, WEB }

    private static final int TICKS = 20;
    private static final int ANSWER_TICKS = 4 * TICKS;
    private static final int LOAD_TICKS = 40 * TICKS;
    private static final int LINK_TICKS = 10 * TICKS;
    private static final long FIRST_MS = 10_000;
    private static final long SKIPPED_MS = 10 * 60_000;
    private static final long NOBODY_MS = 60_000;
    /** Ticks between two names while drawing: slower and slower. */
    private static final int[] DRAW = {2, 2, 2, 2, 2, 3, 3, 3, 4, 4, 5, 6, 8, 10};

    private final Plugin plugin;
    private final SettingsService settings;
    private final SoundNames names = SoundNames.load();
    private final Supplier<Set<String>> where;
    private final Supplier<Set<String>> recorded;
    private final Consumer<Consumer<Collection<UUID>>> send;
    private final Standstill still;
    private final SoundEars ears;
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);

    /** The worlds the challenge runs in. Empty while it doesn't. */
    private Set<String> worlds = Set.of();
    /** Sounds that would stop the game. Read by the threads of the connections. */
    private volatile Set<String> wanted = Set.of();
    private final Map<String, Long> skipped = new HashMap<>();
    private long quietUntil;
    private boolean told;

    private Phase phase = Phase.PLAYING;
    private int left;
    private int turn;
    private SoundNames.One sound;
    private boolean web;
    private UUID drawn;
    private UUID before;
    private Way way;
    private String link;
    private int draws;
    private final Set<UUID> loading = new HashSet<>();
    private BukkitTask clock;
    private int ticks;

    /**
     * @param where    the worlds the challenge runs in now
     * @param recorded the sounds of the game that were replaced already
     * @param send     reads the changed pack, gives it to everyone, and tells who has to load it
     */
    SoundTurns(Plugin plugin, SettingsService settings, Supplier<Set<String>> where, Supplier<Set<String>> recorded, Consumer<Consumer<Collection<UUID>>> send) {
        this.plugin = plugin;
        this.settings = settings;
        this.where = where;
        this.recorded = recorded;
        this.send = send;
        this.still = new Standstill(plugin);
        this.ears = new SoundEars(event -> wanted.contains(event), (who, event) -> Bukkit.getScheduler().runTask(plugin, () -> heard(event, Bukkit.getPlayer(who))));
    }

    void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        follow(Set.of());
    }

    // ---- on and off

    private void follow(Set<String> now) {
        if (now.equals(worlds)) return;
        boolean was = !worlds.isEmpty();
        if (was) release();
        worlds = Set.copyOf(now);
        told = false;
        if (was == now.isEmpty()) {
            say(was ? "challenge: off" : "challenge: on");
            for (Player p : Bukkit.getOnlinePlayers()) if (was) ears.off(p);
            skipped.clear();
        }
        quietUntil = System.currentTimeMillis() + FIRST_MS;
        if (!now.isEmpty()) for (Player p : Bukkit.getOnlinePlayers()) ears.on(p);
        listen();
    }

    /** Works out anew which sounds would stop the game. */
    void listen() {
        if (worlds.isEmpty()) {
            wanted = Set.of();
            return;
        }
        Set<String> have = recorded.get();
        Set<String> out = new HashSet<>();
        for (SoundNames.One one : names.all()) if (!have.contains(one.event())) out.addAll(one.events());
        wanted = Set.copyOf(out);
    }

    void joined(Player p) {
        if (!worlds.isEmpty()) ears.on(p);
    }

    void left(Player p) {
        loading.remove(p.getUniqueId());
        p.hideBossBar(bar);
    }

    private void say(String what) {
        plugin.getLogger().info("Cubora sounds " + what); // the launcher reads these lines
    }

    // ---- hearing

    private boolean plays(Player p) {
        return worlds.contains(p.getWorld().getName()) && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR;
    }

    private List<Player> players() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (worlds.contains(p.getWorld().getName()) && p.getGameMode() != GameMode.SPECTATOR) out.add(p);
        return out;
    }

    private void heard(String event, Player who) {
        if (phase != Phase.PLAYING || !wanted.contains(event) || System.currentTimeMillis() < quietUntil || who == null || !plays(who)) return;
        SoundNames.One one = names.byEvent(event);
        if (one == null || skipped.getOrDefault(one.id(), 0L) > System.currentTimeMillis()) return;
        sound = one;
        turn++;
        web = false;
        draws = 0;
        still.begin(worlds);
        for (Player p : players()) {
            p.closeInventory();
            title(p, "§b" + Msg.tr(p, "Stop!"), "§f" + Msg.tr(p, one.name()), 60);
            p.playSound(p.getLocation(), "block.glass.break", SoundCategory.MASTER, 1f, 0.6f);
            p.showBossBar(bar);
        }
        bar(one.name(), 1f);
        become(Phase.ASKING, ANSWER_TICKS);
        say("turn: " + turn + " " + one.id());
    }

    /** What the server never sends to the one who causes it, because their own game plays it by itself. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (worlds.isEmpty() || e.getFinalDamage() <= 0) return;
        near(e.getEntity().getLocation(), "entity." + e.getEntityType().name().toLowerCase(java.util.Locale.ROOT) + ".hurt");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        near(e.getEntity().getLocation(), "entity.player.death");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        if (e.getItem().getType().isEdible()) near(e.getPlayer().getLocation(), "entity.generic.eat");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p) near(p.getLocation(), "entity.item.pickup");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        near(e.getEntity().getLocation(), "item.totem.use");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        near(e.getLocation(), "entity.generic.explode");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        near(e.getBlock().getLocation(), "entity.generic.explode");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLand(EntityChangeBlockEvent e) {
        if (e.getEntity() instanceof FallingBlock && Tag.ANVIL.isTagged(e.getTo())) near(e.getBlock().getLocation(), "block.anvil.land");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLightning(LightningStrikeEvent e) {
        near(e.getLightning().getLocation(), "entity.lightning_bolt.thunder");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getEntityType() == EntityType.WITHER) near(e.getLocation(), "entity.wither.spawn");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDoor(PlayerInteractEvent e) {
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && Tag.WOODEN_DOORS.isTagged(e.getClickedBlock().getType())
                && e.getClickedBlock().getBlockData() instanceof Openable door && !door.isOpen()) {
            near(e.getClickedBlock().getLocation(), "block.wooden_door.open");
        }
    }

    /** The next tick, so that what caused the sound is over before everything stands still. */
    private void near(org.bukkit.Location at, String event) {
        if (!wanted.contains(event) || phase != Phase.PLAYING) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player p : at.getWorld().getPlayers()) {
                if (!plays(p) || p.getLocation().distanceSquared(at) > 32 * 32) continue;
                heard(event, p);
                return;
            }
        });
    }

    /** Minecraft plays cave noises without telling the server, so here the server has a say. */
    private void caves() {
        if (phase != Phase.PLAYING || !wanted.contains("ambient.cave")) return;
        for (Player p : players()) {
            if (!plays(p) || p.getLocation().getY() > 50 || p.getEyeLocation().getBlock().getLightFromSky() > 0 || ThreadLocalRandom.current().nextInt(60) > 0) continue;
            p.playSound(p.getLocation(), "ambient.cave", SoundCategory.AMBIENT, 1f, 1f);
            heard("ambient.cave", p);
            return;
        }
    }

    // ---- one turn after the other

    private void become(Phase next, int ticksLeft) {
        phase = next;
        left = ticksLeft;
    }

    private void tick() {
        if (++ticks % TICKS == 0) {
            follow(where.get());
            caves();
        }
        if (phase == Phase.PLAYING) return;
        if (players().isEmpty()) {
            say("over: " + turn);
            release();
            return;
        }
        left--;
        switch (phase) {
            case ASKING -> {
                if (left <= 0) nobody("Recording needs the Cubora launcher, open on the computer that runs the server.");
            }
            case DRAWING -> drawing();
            case RECORDING -> recording();
            case LOADING -> {
                if (loading.isEmpty() || left <= 0) {
                    become(Phase.GOING, 4 * TICKS);
                    for (Player p : players()) {
                        p.playSound(p.getLocation(), sound.event(), SoundCategory.MASTER, 1f, 1f);
                        Player maker = Bukkit.getPlayer(drawn);
                        title(p, "§a" + Msg.tr(p, sound.name()), "§7" + (maker == null ? "" : Msg.tr(p, "made by " + maker.getName())), 25);
                    }
                }
            }
            case GOING -> {
                if (left <= 0) {
                    release();
                    return;
                }
                if (left % TICKS == 0 && left / TICKS <= 3) for (Player p : players()) {
                    title(p, "§e" + left / TICKS, "", 20);
                    p.playSound(p.getLocation(), "block.note_block.hat", SoundCategory.MASTER, 1f, 1f);
                }
            }
            default -> { }
        }
    }

    /** The launcher answered: it is there, and maybe has a page for friends. */
    void answered(int number, boolean friends) {
        if (phase != Phase.ASKING || number != turn) return;
        web = friends;
        if (pool().isEmpty()) {
            nobody(friends ? "Nobody here can record a sound." : "Your friends can not record right now. The Sounds page of the launcher says why.");
            return;
        }
        become(Phase.DRAWING, DRAW[0]);
        draws = 0;
    }

    private List<Player> pool() {
        List<Player> out = new ArrayList<>();
        for (Player p : players()) if (way(p) != null) out.add(p);
        if (out.size() > 2) out.removeIf(p -> p.getUniqueId().equals(before));
        return out;
    }

    /** Null for those who can not record: a console has neither the launcher nor a page to open. */
    private Way way(Player p) {
        if (isBedrock(p.getUniqueId())) return null;
        return atHome(p) ? Way.LAUNCHER : web ? Way.WEB : null;
    }

    static boolean isBedrock(UUID id) {
        return id.getMostSignificantBits() == 0;
    }

    /**
     * Whether this player sits at the computer the server runs on. Both the connection and the address that was typed
     * have to say so: whoever comes through a tunnel such as playit.gg also arrives from this computer.
     */
    private static boolean atHome(Player p) {
        InetSocketAddress from = p.getAddress();
        InetSocketAddress typed = p.getVirtualHost();
        if (from == null || typed == null || !own(from.getAddress())) return false;
        String host = typed.getHostString().replaceAll("\\.$", "");
        if (host.equalsIgnoreCase("localhost")) return true;
        if (!host.matches("[0-9.]+|[0-9a-fA-F:]*:[0-9a-fA-F:.%]*")) return false; // a name: not looked up here
        try {
            return own(InetAddress.getByName(host));
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static boolean own(InetAddress address) {
        try {
            return address != null && (address.isLoopbackAddress() || NetworkInterface.getByInetAddress(address) != null);
        } catch (SocketException e) {
            return false;
        }
    }

    private void drawing() {
        if (left > 0) return;
        List<Player> pool = pool();
        if (pool.isEmpty()) {
            nobody("Nobody here can record a sound.");
            return;
        }
        Player shown = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        if (draws < DRAW.length && pool.size() > 1) {
            for (Player p : players()) {
                title(p, "§e" + shown.getName(), "§f" + Msg.tr(p, sound.name()), 40);
                p.playSound(p.getLocation(), "block.note_block.hat", SoundCategory.MASTER, 1f, 0.8f + draws * 0.06f);
            }
            left = DRAW[draws++];
            return;
        }
        drawn = shown.getUniqueId();
        before = drawn;
        way = way(shown);
        link = null;
        int seconds = (int) settings.getInt("sounds.record-seconds");
        for (Player p : players()) {
            title(p, "§a" + shown.getName(), Msg.tr(p, p == shown ? "Your turn! Make this sound: " + sound.name() : "makes the sound: " + sound.name()), 80);
            p.playSound(p.getLocation(), "entity.player.levelup", SoundCategory.MASTER, 1f, 1f);
        }
        become(Phase.RECORDING, seconds * TICKS);
        say("drawn: " + turn + " " + shown.getName() + " " + sound.id() + " " + seconds + " " + (way == Way.LAUNCHER ? "here" : "web"));
        if (way == Way.LAUNCHER) Msg.info(shown, "The recording window opens in the Cubora launcher on this computer.");
    }

    private void recording() {
        Player p = drawn == null ? null : Bukkit.getPlayer(drawn);
        int all = (int) settings.getInt("sounds.record-seconds") * TICKS;
        if (p == null || !worlds.contains(p.getWorld().getName())) { // gone: somebody else
            say("over: " + turn);
            turn++;
            draws = 0;
            become(Phase.ASKING, ANSWER_TICKS);
            say("turn: " + turn + " " + sound.id());
            return;
        }
        if (left <= 0 || way == Way.WEB && link == null && all - left > LINK_TICKS) {
            passed(turn);
            return;
        }
        if (left % 4 == 0) bar(p.getName() + ": " + sound.name(), Math.min(1f, left / (float) all));
        if (way == Way.WEB && link != null && left % (2 * TICKS) == 0) p.sendActionBar(line(Msg.tr(p, "§eYour turn! Open the link in the chat.")));
    }

    /** The page on which the drawn player records. */
    void linked(int number, String url) {
        Player p = drawn == null ? null : Bukkit.getPlayer(drawn);
        if (phase != Phase.RECORDING || number != turn || p == null || way != Way.WEB || !url.startsWith("https://")) return;
        link = url;
        p.sendMessage(line("§b§l" + Msg.tr(p, "Click here to record: " + sound.name())).clickEvent(ClickEvent.openUrl(url)));
        ask(p);
    }

    private void ask(Player p) {
        String url = link;
        SoundNames.One now = sound;
        int number = turn;
        Dialogs.screen("Your turn: " + now.name())
                .text("Your browser opens a page where you record it. Allow the microphone there, then come back.")
                .link("Open the recording page", url, Material.JUKEBOX)
                .button("Hear the sound", Material.NOTE_BLOCK, v -> {
                    v.playSound(v.getLocation(), now.event(), SoundCategory.MASTER, 1f, 1f);
                    Dialogs.keep(v);
                })
                .button("Skip this sound", Material.BARRIER, v -> {
                    if (v.getUniqueId().equals(drawn)) passed(number);
                })
                .open(p);
    }

    /** The recording is in the pack. */
    void made(int number) {
        if (phase != Phase.RECORDING || number != turn) return;
        Player maker = Bukkit.getPlayer(drawn);
        if (maker != null) Dialogs.close(maker);
        become(Phase.LOADING, LOAD_TICKS);
        loading.clear();
        loading.add(drawn); // until it is known who has to load it
        for (Player p : players()) title(p, "§a" + Msg.tr(p, "Recorded!"), "§7" + Msg.tr(p, "Your game loads the new sound."), 40);
        bar("Your game loads the new sound.", 1f);
        send.accept(who -> {
            if (phase != Phase.LOADING || number != turn) return;
            loading.clear();
            loading.addAll(who);
            listen();
        });
    }

    /** This player's game has the pack, or will not take it. */
    void loaded(UUID who) {
        loading.remove(who);
    }

    /** They don't want to, or took too long. That sound is left alone for a while. */
    void passed(int number) {
        if (number != turn || phase != Phase.RECORDING && phase != Phase.DRAWING && phase != Phase.ASKING) return;
        Player p = drawn == null ? null : Bukkit.getPlayer(drawn);
        if (p != null) Dialogs.close(p);
        skipped.put(sound.id(), System.currentTimeMillis() + SKIPPED_MS);
        say("over: " + turn);
        become(Phase.GOING, 3 * TICKS + 1);
    }

    /** The player who was drawn, or staff, skips it. False when there is nothing to skip. */
    boolean skip(Player by, boolean staff) {
        if (phase == Phase.PLAYING || phase == Phase.GOING || phase == Phase.LOADING || !staff && !by.getUniqueId().equals(drawn)) return false;
        passed(turn);
        return true;
    }

    /** Shows the drawn player their screen again. */
    boolean open(Player p) {
        if (phase != Phase.RECORDING || !p.getUniqueId().equals(drawn) || link == null) return false;
        ask(p);
        return true;
    }

    private void nobody(String why) {
        say("over: " + turn);
        if (!told) for (Player p : players()) Msg.info(p, why);
        told = true;
        release();
        quietUntil = System.currentTimeMillis() + NOBODY_MS;
    }

    /** The game goes on. */
    private void release() {
        boolean played = phase == Phase.GOING;
        phase = Phase.PLAYING;
        drawn = null;
        link = null;
        loading.clear();
        still.end();
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(bar);
            if (played && worlds.contains(p.getWorld().getName())) p.playSound(p.getLocation(), "block.note_block.pling", SoundCategory.MASTER, 1f, 1.6f);
        }
        quietUntil = System.currentTimeMillis() + settings.getInt("sounds.pause-seconds") * 1000;
    }

    // ---- what is on the screen

    /** {@code ticks} is how long it stays. */
    private static void title(Player p, String text, String below, int ticks) {
        p.showTitle(Title.title(line(text), line(below), Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L), Duration.ofMillis(200))));
    }

    private void bar(String text, float share) {
        bar.name(line("§f" + text)).progress(Math.max(0f, share));
    }

    private static Component line(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text);
    }
}
