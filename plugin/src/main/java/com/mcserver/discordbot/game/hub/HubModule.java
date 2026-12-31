package com.mcserver.discordbot.game.hub;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.SavedLocation;
import com.mcserver.discordbot.game.arena.ArenasModule;
import com.mcserver.discordbot.game.arena.Blueprint;
import com.mcserver.discordbot.game.arena.GameKind;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.mode.BlockJobs;
import com.mcserver.discordbot.game.login.LoginModule;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.teleport.SafeLocation;
import com.mcserver.discordbot.game.teleport.TeleportService;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Names;
import com.mcserver.discordbot.game.util.Places;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.game.worlds.WorldsModule;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * The {@code hub} module: a ready-made village as the lobby, figures that take players to the game modes, and an endless
 * parkour. {@code /hub}. Players' items stay as they are; the hub only remembers where they came from, and "Survival"
 * takes them back there. Main thread, except where a store is used.
 */
public final class HubModule implements CommandExecutor, TabCompleter {

    public static final String USE = "cubora.hub";
    public static final String ADMIN = "cubora.hub.admin";

    /** Arenas that {@code /hub games} builds stand in the hub's world, this far away from the hub. */
    private static final int ARENAS_Z = 500;
    /** Uploaded lobbies stand here, side by side. */
    private static final int OWN_X = 2000, OWN_GAP = 1200, OWN_Z = -600;
    /** How long the hub may be built in one tick, in nanoseconds. */
    private static final long BUILD_TIME = 20_000_000;
    private static final long CLICK_MILLIS = 600;
    private static final String PARKOUR = "parkour";
    private static final String MINIGAMES = "minigames";
    /** Figures the hub had before: the one for all minigames leads to what they stood for. */
    private static final Set<String> OLD = Set.of("games", "duels", "sheep", "factions", "islands");
    /** Starts the id of a figure that leads to a world of the worlds module. */
    private static final String DOOR = "world_";
    private static final List<String> STAFF = List.of("build", "rebuild", "games", "figures", "edit", "setspawn", "setparkour", "npc", "mob");
    private static final List<String> NPC = List.of("list", "create", "move", "look", "name", "about", "action", "delete");
    private static final Map<String, String> CHAT = Map.ofEntries(Map.entry("lime", "§a"), Map.entry("light_blue", "§b"), Map.entry("cyan", "§3"), Map.entry("yellow", "§e"),
            Map.entry("orange", "§6"), Map.entry("red", "§c"), Map.entry("magenta", "§d"), Map.entry("purple", "§5"), Map.entry("blue", "§9"), Map.entry("pink", "§d"),
            Map.entry("white", "§f"), Map.entry("green", "§2"), Map.entry("brown", "§6"), Map.entry("light_gray", "§f"), Map.entry("gray", "§b"), Map.entry("black", "§d"));

    /** A game mode the hub can add a figure for by itself. {@code module} is null when it is always there; with {@code a|b} either will do. */
    private record Mode(String id, String module, String action, String look, String icon, String name, String about) { }

    private static final List<Mode> MODES = modes();

    private final Plugin plugin;
    private final Database db;
    private final SettingsService settings;
    private final HubStore store;
    private final TeleportService teleports;
    private final ArenasModule arenas;
    private final AuditLog audit;
    private final Predicate<String> running;
    private final Predicate<Player> inMatch;
    private final Function<Player, String> busy;
    private final Supplier<Location> spawn;
    private final BlockJobs blocks;
    private final HubFigures figures = new HubFigures();
    private final EndlessParkour parkour;
    private final HubPerks perks;
    private final Confirm confirm = new Confirm();
    private final Map<String, HubNpc> npcs = new TreeMap<>();
    private final Map<UUID, Long> clicked = new HashMap<>();
    private final Set<UUID> editing = new HashSet<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private WorldsModule worlds;
    private java.util.function.BooleanSupplier anyGame = () -> false;
    private java.util.function.IntSupplier inGames = () -> 0;
    private Runnable closing = () -> { };
    private SavedLocation hub;
    private SavedLocation plate;
    private boolean built;
    private boolean building;
    private final Arrival arrival = new Arrival(this::arriving);
    /** Who comes in where they left, because something goes on there. */
    private java.util.function.BiPredicate<UUID, World> stays = (player, world) -> false;
    /** Players arrive in a lobby the owner uploaded, not in the village. */
    private boolean own;
    /** The season whose decorations stand, or {@code off}. */
    private String season = "off";
    private BukkitTask decorating;
    /** Goes up whenever a change of decorations must not happen any more. */
    private int decoration;
    private boolean working;
    private int seconds;

    /**
     * @param inMatch the player's own items are kept aside because they are in an arena
     * @param busy    why a player can't go to the hub right now, or null
     * @param spawn   where players without a place to go back to land
     */
    public HubModule(Plugin plugin, Database db, SettingsService settings, HubStore store, TeleportService teleports, ArenasModule arenas, AuditLog audit,
                     Predicate<String> running, Predicate<Player> inMatch, Function<Player, String> busy, Supplier<Location> spawn) {
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        this.store = store;
        this.teleports = teleports;
        this.arenas = arenas;
        this.audit = audit;
        this.running = running;
        this.inMatch = inMatch;
        this.busy = busy;
        this.spawn = spawn;
        this.blocks = new BlockJobs(plugin);
        this.parkour = new EndlessParkour(plugin, db, store, settings, () -> plate == null ? null : plate.toLocation());
        this.perks = new HubPerks(settings, this::safe, p -> parkour.running(p.getUniqueId()), p -> worlds.itemsReady(p),
                p -> { if (!justClicked(p)) menu(p); }, p -> plate != null && settings.getBoolean("hub.parkour"), p -> { if (!justClicked(p)) startParkour(p); });
    }

    private static List<Mode> modes() {
        return List.of(
                new Mode("survival", null, "survival", "villager", "GRASS_BLOCK", "Survival", "Normal Minecraft"),
                new Mode("skyblock", "islands", "command skyblock", "turtle", "OAK_SAPLING", "Skyblock", "Your island in the sky"),
                new Mode("plots", "plots", "command plot home", "sheep", "SCAFFOLDING", "Creative Plots", "Build on a plot of your own"),
                new Mode("mines", "mines", "command mine", "donkey", "IRON_PICKAXE", "Mines", "Dig, sell and rank up"),
                new Mode(MINIGAMES, null, "games", "piglin", "IRON_SWORD", "Duels", "One against one, team fights and short games"));
    }

    /** The lines of the chest of game modes, with the kinds of world and the modes that belong there. */
    private enum Line {
        SURVIVAL("Survival", "§a", Material.LIME_STAINED_GLASS_PANE, Set.of("survival", "lifesteal", "hardcore", "manhunt", "fun", "crystal", "factions", "mines")),
        SKYBLOCK("Skyblock", "§b", Material.LIGHT_BLUE_STAINED_GLASS_PANE, Set.of("skyblock", "oneblock")),
        CREATIVE("Creative", "§e", Material.YELLOW_STAINED_GLASS_PANE, Set.of("creative", "plots")),
        GAMES("Games", "§d", Material.MAGENTA_STAINED_GLASS_PANE, Set.of(HubModule.MINIGAMES, "duels", "chaos", PARKOUR, "endless")),
        MORE("More", "§f", Material.WHITE_STAINED_GLASS_PANE, Set.of());

        final String label;
        final String colour;
        final Material pane;
        final Set<String> kinds;

        Line(String label, String colour, Material pane, Set<String> kinds) {
            this.label = label;
            this.colour = colour;
            this.pane = pane;
            this.kinds = kinds;
        }

        static Line of(String kind) {
            for (Line l : values()) if (l.kinds.contains(kind)) return l;
            return MORE;
        }
    }

    /** One item of that chest. */
    private record Tile(Line line, Material icon, String name, String about, int playing, java.util.function.Consumer<Player> click) { }

    private static Mode mode(String id) {
        for (Mode m : MODES) if (m.id().equals(id)) return m;
        return null;
    }

    /** The worlds players can choose from: who is in them and how to get there. */
    public void worlds(WorldsModule worlds) {
        this.worlds = worlds;
    }

    /** @param any whether there is a minigame to play @param playing how many are in one */
    public void minigames(java.util.function.BooleanSupplier any, java.util.function.IntSupplier playing) {
        anyGame = any;
        inGames = playing;
    }

    /** @param rule who comes in where they left, and not at the hub. */
    public void stays(java.util.function.BiPredicate<UUID, World> rule) {
        stays = rule;
    }

    /** @param before called when the hub begins to be built */
    public void closing(Runnable before) {
        closing = before;
    }

    public boolean ready() {
        return built && !building;
    }

    /** Where players arrive, or null while there is no hub. */
    public Location arrival() {
        return hub == null || building ? null : hub.toLocation();
    }

    // ---- a lobby the owner brought along

    public boolean isOwn() {
        return own;
    }

    /** Where the next uploaded lobby goes in the hub's empty world, clear of the village and of earlier ones. */
    public Location nextOwn() {
        String last = store.get("own-place");
        int n = last == null ? 0 : Integer.parseInt(last) + 1;
        db.async(() -> store.put("own-place", String.valueOf(n)));
        return new Location(prepareWorld(), OWN_X + n * OWN_GAP, HubPlan.GROUND, OWN_Z);
    }

    /** Players arrive here from now on, with the figures and the start of the parkour around them. */
    public void own(CommandSender by, Location stand, String file) {
        own = true;
        hub = SavedLocation.of(stand);
        // Never where players arrive, or the parkour would begin on its own. Without a free place there is none.
        Location at = null;
        for (int far = 8; far >= 3 && at == null; far--) {
            for (int side = 0; side < 360 && at == null; side += 45) {
                SavedLocation turned = new SavedLocation(hub.world(), hub.x(), hub.y(), hub.z(), hub.yaw() + side, 0);
                Location there = stand.clone().add(front(turned, far));
                if (SafeLocation.isSafe(there)) at = there.getBlock().getLocation();
            }
        }
        if (at != null) at.getBlock().setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
        moved(by, at == null ? null : SavedLocation.of(at), file);
    }

    /** Back to the village. */
    public void village(CommandSender by) {
        own = false;
        hub = at(HubPlan.SPAWN);
        moved(by, villagePlate(), null);
    }

    private void moved(CommandSender by, SavedLocation start, String file) {
        parkour.stop();
        plate = start;
        SavedLocation spawnNow = hub;
        db.async(() -> {
            store.put("spawn", Places.write(spawnNow));
            if (start == null) store.remove(PARKOUR);
            else store.put(PARKOUR, Places.write(start));
            if (file == null) store.remove("own");
            else store.put("own", file);
        });
        HubNpc jumper = npcs.get(PARKOUR);
        if (jumper != null) keep(new HubNpc(PARKOUR, jumper.look(), jumper.action(), jumper.name(), jumper.about(), parkourFigure(), -1, jumper.hidden()));
        arrange();
        log(by, "lobby", file == null ? "village" : file);
        for (Player p : Bukkit.getOnlinePlayers()) if (safe(p)) p.teleport(hub.toLocation());
    }

    public boolean building() {
        return building;
    }

    /** Builds the hub unless it stands. Null when it stands or is on its way, or the reason why not. */
    public String ensure(CommandSender by) {
        if (built || building || hub != null) return null;
        if (store.get("world") == null && ModeWorlds.folderExists(ModeWorlds.hub())) return "There is already a folder called " + ModeWorlds.hub() + " on the server that Cubora did not make. Move it away first.";
        build(by, false);
        return building ? null : "The world could not be created (see the server log).";
    }

    /** A world got another name, so its figure does too. */
    public void renamed(String world, String name) {
        HubNpc n = npcs.get(world.equals("survival") ? world : DOOR + world);
        if (n != null) keep(n.name("§a§l" + name));
    }

    /** Staff chose another look or description for a world. */
    public void dressed(String world, String about, String look) {
        HubNpc n = npcs.get(world.equals("survival") ? world : DOOR + world);
        if (n != null) keep(n.about(about).look(look));
    }

    /** The world a figure stands for, or null. */
    private WorldsModule.Door door(HubNpc n) {
        for (WorldsModule.Door d : worlds.doors()) {
            if (n.id().equals(DOOR + d.id()) || n.action().kind() == HubAction.Kind.WORLD && n.action().value().equals(d.world())
                    || n.action().kind() == HubAction.Kind.SURVIVAL && d.id().equals("survival")) return d;
        }
        return null;
    }

    public List<Listener> listeners() {
        return List.of(new HubListener(this), new HubGuard(this), parkour, perks);
    }

    public void start() {
        // Whoever deleted the world can build it again.
        built = store.get("built") != null && ModeWorlds.folderExists(ModeWorlds.hub());
        boolean old = built && !String.valueOf(HubPlan.VERSION).equals(store.get("plan"));
        if (old) keepOld();
        if (built && prepareWorld() == null) throw new IllegalStateException("the hub world could not be loaded");
        hub = Places.read(store.get("spawn"));
        plate = Places.read(store.get(PARKOUR));
        own = store.get("own") != null;
        npcs.clear();
        for (HubNpc n : store.npcs()) npcs.put(n.id(), n);
        parkour.load();
        arrival.start(plugin);
        String stands = store.get("season");
        season = stands == null ? "off" : stands;
        seconds = 0;
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, parkour::tick, 1, 1));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, figures::look, 20, 3));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::rescue, 20, 5));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, perks::tick, 20, 5));
        // Not at once: the modules the figures lead to may still be starting.
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::second, 40, 20));
        if (old) build(Bukkit.getConsoleSender(), true);
        else if (built && !String.valueOf(HubPlan.ADDED).equals(store.get("plan-added"))) add();
    }

    /** The lobby is built anew when Cubora has a better plan for it. What stood there before is copied first. */
    private void keepOld() {
        File from = ModeWorlds.folder(ModeWorlds.hub());
        Path to = plugin.getDataFolder().toPath().resolve("old-lobby");
        for (int n = 2; Files.exists(to); n++) to = to.resolveSibling("old-lobby-" + n);
        Path goal = to;
        try (Stream<Path> all = Files.walk(from.toPath())) {
            for (Path one : (Iterable<Path>) all::iterator) {
                if (one.getFileName().toString().equals("session.lock")) continue;
                Path copy = goal.resolve(from.toPath().relativize(one).toString());
                if (Files.isDirectory(one)) Files.createDirectories(copy);
                else Files.copy(one, copy);
            }
        } catch (IOException e) {
            throw new IllegalStateException("the old lobby could not be copied before building the new one: " + e.getMessage());
        }
        plugin.getLogger().info("The lobby gets its new look. A copy of the old one is in " + goal + ".");
    }

    /** Small things that came to the plan later: only where they go, so nothing else the owner built is touched. */
    private void add() {
        java.util.concurrent.CompletableFuture.supplyAsync(HubPlan::make).whenComplete((plan, error) -> Tasks.sync(plugin, () -> {
            World world = Bukkit.getWorld(ModeWorlds.hub());
            if (plan == null || world == null || tasks.isEmpty()) return;
            for (int[] at : HubPlan.added()) {
                String name = plan.at(at[0], at[1], at[2]);
                world.getBlockAt(at[0], at[1], at[2]).setBlockData(name == null ? Material.AIR.createBlockData() : block(name), false);
            }
            db.async(() -> store.put("plan-added", String.valueOf(HubPlan.ADDED)));
        }));
    }

    /** True while the player is on the endless parkour. */
    public boolean onParkour(UUID player) {
        return parkour.running(player);
    }

    public void stop() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        arrival.stop();
        parkour.stop();
        perks.stop();
        blocks.stop();
        figures.clear();
        building = false;
        stopDecorating();
        editing.clear();
        clicked.clear();
        confirm.clear();
        World world = Bukkit.getWorld(ModeWorlds.hub());
        if (world != null) world.removePluginChunkTickets(plugin);
        // Nobody can do anything here while the hub is off.
        if (world != null && !Bukkit.isStopping()) for (Player p : world.getPlayers()) if (!inMatch.test(p)) p.teleport(way(store.place(p.getUniqueId())));
    }

    // ---- what the listeners ask

    public boolean protects(World world) {
        return world.getName().equals(ModeWorlds.hub()) && settings.getBoolean("hub.protect");
    }

    boolean mayBuild(Player p) {
        return inMatch.test(p) || p.hasPermission(ADMIN) && (p.getGameMode() == GameMode.CREATIVE || editing.contains(p.getUniqueId()));
    }

    boolean inMatch(Player p) {
        return inMatch.test(p);
    }

    /** At the hub itself, not in an arena of the same world. */
    boolean atHub(Location at) {
        if (at.getWorld() == null) return false;
        if (at.getWorld().getName().equals(ModeWorlds.hub())) return at.getZ() < ARENAS_Z - 200;
        return hub != null && at.getWorld().getName().equals(hub.world()) && Math.hypot(at.getX() - hub.x(), at.getZ() - hub.z()) < 64;
    }

    /** In the ready-made hub nobody is hurt or hungry. An own lobby keeps its own rules. */
    boolean safe(Player p) {
        return p.getWorld().getName().equals(ModeWorlds.hub()) && atHub(p.getLocation()) && !inMatch.test(p);
    }

    HubFigures figures() {
        return figures;
    }

    boolean isPlate(Location block) {
        return plate != null && block.getWorld().getName().equals(plate.world()) && block.getBlockX() == (int) Math.floor(plate.x())
                && block.getBlockY() == (int) Math.floor(plate.y()) && block.getBlockZ() == (int) Math.floor(plate.z());
    }

    void plate(Player p) {
        if (!inMatch.test(p) && once(p)) startParkour(p);
    }

    void launchPad(Player p) {
        if (settings.getBoolean("hub.launch-pads") && safe(p) && !p.isFlying() && !parkour.running(p.getUniqueId()) && once(p)) HubPerks.launch(p);
    }

    void click(Player p, String key) {
        HubNpc n = npcs.get(key);
        if (n != null && !LoginModule.waiting(p) && !inMatch.test(p) && once(p)) act(p, n);
    }

    /** Some animals let the click through to what is in the hand, which must not open the list of modes as well. */
    private boolean justClicked(Player p) {
        Long last = clicked.get(p.getUniqueId());
        return last != null && System.currentTimeMillis() - last < CLICK_MILLIS;
    }

    private boolean once(Player p) {
        long now = System.currentTimeMillis();
        Long last = clicked.get(p.getUniqueId());
        if (last != null && now - last < CLICK_MILLIS) return false;
        clicked.put(p.getUniqueId(), now);
        return true;
    }

    void gone(Player p) {
        clicked.remove(p.getUniqueId());
        editing.remove(p.getUniqueId());
    }

    /** Where someone comes in who would come in at {@code from}, or null to leave it. */
    private Location arriving(UUID player, Location from) {
        SavedLocation at = building ? null : hub;
        Location to = at == null ? null : at.toLocation();
        if (to == null || from.getWorld() == null || !settings.getBoolean("hub.on-join") || stays.test(player, from.getWorld())) return null;
        return to;
    }

    void joined(Player p) {
        Location from = arrival.from(p.getUniqueId());
        if (from != null && !p.isDead() && p.hasPlayedBefore() && p.getWorld().getName().equals(ModeWorlds.hub())) {
            if (!p.hasPermission(USE) || busy.apply(p) != null) {
                Tasks.sync(plugin, () -> {
                    if (p.isOnline() && !p.isDead()) p.teleport(from);
                });
            } else {
                remember(p, from);
                worlds.left(p, from);
            }
        }
        bring(p);
    }

    /** Who did not come in at the hub is brought there now. */
    private void bring(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && p.isDead()) { // left while dead: once they are alive again
                bring(p);
                return;
            }
            Location to = hub == null || building ? null : hub.toLocation();
            if (!p.isOnline() || to == null || p.isDead() || busy.apply(p) != null || inMatch.test(p)) return;
            boolean here = p.getWorld().getName().equals(ModeWorlds.hub()) && atHub(p.getLocation());
            if (here && p.getLocation().distanceSquared(to) < 4) return;
            if (here || settings.getBoolean("hub.on-join") && p.hasPermission(USE)) {
                remember(p, p.getLocation());
                p.teleport(to);
            }
        }, 5L); // after the first-join teleport to spawn
    }

    /** Keeps the place a player comes from, unless they are at the hub already. */
    void remember(Player p, Location from) {
        if (atHub(from) || inMatch.test(p) || from.getWorld().getName().equals(ModeWorlds.hub())) return;
        SavedLocation at = SavedLocation.of(from);
        UUID u = p.getUniqueId();
        db.async(() -> store.place(u, at));
    }

    // ---- every few ticks

    private void rescue() {
        World world = Bukkit.getWorld(ModeWorlds.hub());
        Location to = hub == null ? null : hub.toLocation();
        if (world == null || to == null) return;
        for (Player p : world.getPlayers()) {
            if (p.getLocation().getY() < HubPlan.MIN_Y && safe(p) && !p.isFlying()) {
                p.setFallDistance(0);
                p.teleport(to);
            }
        }
    }

    private void second() {
        if (building) return;
        if (seconds++ % 60 == 0) decorate();
        fillPads();
        List<HubFigures.Wanted> wanted = new ArrayList<>();
        for (HubNpc n : npcs.values()) {
            Location at = shows(n) ? n.place().toLocation() : null;
            if (at != null) wanted.add(new HubFigures.Wanted(n.id(), at, n.look(), label(n)));
        }
        Location board = plate == null || !settings.getBoolean("hub.parkour") ? null : plate.toLocation();
        if (board != null) wanted.add(new HubFigures.Wanted(" board", board.add(0.5, 2.6, -1), null, board()));
        String welcome = settings.get("hub.welcome").strip();
        Location sign = !built || welcome.isEmpty() ? null : own ? hub.toLocation() : at(HubPlan.WELCOME).toLocation();
        if (sign != null) {
            if (own) sign.add(front(hub, 5)).add(0, 4, 0);
            wanted.add(new HubFigures.Wanted(" welcome", sign, null, colours(welcome) + "\n§7" + Msg.tr(null, settings.getBoolean("hub.figures") ? "Click a figure or use the compass" : "Use the compass to play")));
        }
        figures.show(wanted);
        for (Player p : Bukkit.getOnlinePlayers()) if (safe(p) && !parkour.running(p.getUniqueId())) explain(p);
    }

    /** What the figure right in front of a player leads to. The label has no room for it, because they stand side by side. */
    private void explain(Player p) {
        HubNpc near = null;
        double best = 4.5 * 4.5;
        for (HubNpc n : npcs.values()) {
            Location at = shows(n) ? n.place().toLocation() : null;
            if (at == null || !at.getWorld().equals(p.getWorld())) continue;
            double d = at.distanceSquared(p.getLocation());
            if (d < best && at.add(0, 1, 0).subtract(p.getEyeLocation()).toVector().angle(p.getLocation().getDirection()) < 0.6) {
                best = d;
                near = n;
            }
        }
        if (near != null && !near.about().isEmpty()) p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize(near.name() + "§r§7: " + Msg.tr(p, near.about())));
    }

    private String label(HubNpc n) {
        if (closed(n)) return n.name() + "\n§c" + Msg.tr(null, "Closed right now");
        int playing = playing(n);
        return playing == 0 ? n.name() : n.name() + "\n§7" + Msg.tr(null, playing + " playing");
    }

    /** How many are where a figure leads. */
    private int playing(HubNpc n) {
        int playing = 0;
        List<WorldsModule.Door> group = group(n);
        if (!group.isEmpty()) {
            for (WorldsModule.Door d : group) playing += worlds.online(d.id());
            return playing;
        }
        switch (n.action().kind()) {
            case GAME -> playing = arenas.playing(GameKind.find(n.action().value())) + arenas.waiting(GameKind.find(n.action().value()));
            case GAMES -> playing = inGames.getAsInt();
            case SURVIVAL -> {
                for (Player p : Bukkit.getOnlinePlayers()) if (!p.getWorld().getName().equals(ModeWorlds.hub()) && !inMatch.test(p)) playing++;
            }
            case WORLD -> {
                World w = Bukkit.getWorld(n.action().value());
                playing = w == null ? 0 : w.getPlayers().size();
            }
            default -> { }
        }
        return playing;
    }

    private boolean closed(HubNpc n) {
        if (!available(n)) return true;
        return switch (n.action().kind()) {
            case GAME -> !running.test("arenas") || arenas.openFor(GameKind.find(n.action().value())).isEmpty();
            case WORLD -> Bukkit.getWorld(n.action().value()) == null;
            case PARKOUR -> plate == null || !settings.getBoolean("hub.parkour");
            default -> false;
        };
    }

    private boolean on(String modules) {
        for (String one : modules.split("\\|")) if (running.test(one)) return true;
        return false;
    }

    /** Is what this figure stands for switched on at this server? */
    private boolean available(HubNpc n) {
        Mode m = mode(n.id());
        if (m != null && m.id().equals("survival")) return !worlds.closed("survival");
        if (m != null && m.id().equals("skyblock")) return on(m.module()) || !family().isEmpty();
        if (m != null && m.module() != null && !on(m.module()) && door(n) == null) return false;
        if (n.id().startsWith(DOOR)) {
            WorldsModule.Door d = door(n);
            if (d == null || !worlds.works(d.id())) return false;
        }
        return switch (n.action().kind()) {
            case GAMES -> anyGame.getAsBoolean() && !open("duels");
            case GAME -> running.test("arenas") && !arenas.openFor(GameKind.find(n.action().value())).isEmpty();
            case PARKOUR -> lobbyParkour();
            default -> true;
        };
    }

    /** Whether there is a world of this kind to go to. */
    private boolean open(String kind) {
        return worlds.doors().stream().anyMatch(d -> d.kind().equals(kind) && worlds.works(d.id()));
    }

    /** The one in the hub. A world of its own takes its place. */
    private boolean lobbyParkour() {
        return plate != null && settings.getBoolean("hub.parkour") && !open("parkour") && !open("endless");
    }

    private boolean shows(HubNpc n) {
        return settings.getBoolean("hub.figures") && !n.hidden() && n.pad() != HubNpc.RESTING && available(n);
    }

    private static boolean skyKind(String kind) {
        return kind.equals("skyblock");
    }

    /** The open worlds behind the Skyblock figure. */
    private List<WorldsModule.Door> family() {
        return worlds.doors().stream().filter(d -> skyKind(d.kind()) && worlds.works(d.id())).toList();
    }

    /** The id of the figure that stands for a world, when it is the first of its kind. */
    private static String figureId(WorldsModule.Door d) {
        return d.id().equals("survival") ? "survival" : DOOR + d.id();
    }

    /** The worlds a figure leads to: several when it stands for a mode that has more than one. Empty when it leads elsewhere. */
    private List<WorldsModule.Door> group(HubNpc n) {
        if (n.id().equals("skyblock")) {
            List<WorldsModule.Door> family = family();
            return family.size() < 2 ? List.of() : family;
        }
        WorldsModule.Door door = door(n);
        if (door == null) return List.of();
        List<WorldsModule.Door> same = worlds.doors().stream().filter(d -> d.kind().equals(door.kind()) && worlds.works(d.id())).toList();
        return !same.isEmpty() && n.id().equals(figureId(same.get(0))) ? same : List.of(door);
    }

    private String board() {
        StringBuilder out = new StringBuilder("§b§l" + Msg.tr(null, "Endless Parkour") + "\n§7" + Msg.tr(null, "Step on the golden plate"));
        int n = 0;
        for (HubStore.Best b : parkour.top()) {
            if (++n > 5) break;
            out.append("\n").append(n == 1 ? "§6" : n == 2 ? "§f" : n == 3 ? "§c" : "§7").append(n).append(". ").append(b.name()).append(" §b").append(b.jumps());
        }
        return out.toString();
    }

    private static SavedLocation at(HubPlan.Pad p) {
        return new SavedLocation(ModeWorlds.hub(), p.x(), p.y(), p.z(), p.yaw(), 0);
    }

    /** Gives every game mode that can be played a figure in a free house, and takes the house back while it is off. */
    private void fillPads() {
        if (!built) return;
        List<HubPlan.Pad> pads = HubPlan.pads();
        // Before version 2 of the plan every game had a figure of its own.
        for (HubNpc n : List.copyOf(npcs.values())) if (n.id().startsWith("game_") && n.pad() >= 0) forget(n.id());
        // Those of an owner keep their place, whatever they are called.
        for (HubNpc n : List.copyOf(npcs.values())) {
            boolean made = n.pad() != -1 || n.hidden() || n.action().kind() == HubAction.Kind.GAMES;
            if (OLD.contains(n.id()) && made) forget(n.id());
        }
        Map<String, WorldsModule.Door> first = first();
        for (HubNpc n : List.copyOf(npcs.values())) {
            if (!n.id().startsWith(DOOR) || n.pad() == -1) continue;
            WorldsModule.Door d = door(n);
            // A world that was removed takes its figure along.
            if (d == null || skyKind(d.kind()) || first.containsKey(d.kind()) && !n.id().equals(figureId(first.get(d.kind())))) forget(n.id());
        }
        for (String[] was : new String[][] {{"plots", "Plots", "Creative Plots"}, {PARKOUR, "Parkour", "Endless Parkour"}, {MINIGAMES, "Minigames", "Duels"}}) { // as they were called before
            HubNpc n = npcs.get(was[0]);
            if (n != null && n.name().endsWith("§l" + was[1])) keep(n.name(n.name().replace(was[1], was[2])));
        }
        boolean moved = false;
        for (HubNpc n : List.copyOf(npcs.values())) {
            if (!n.hidden() && n.pad() >= 0 && !available(n)) {
                keep(n.rest());
                moved = true;
            }
        }
        if (moved) arrange();
        Set<Integer> taken = new HashSet<>();
        for (HubNpc n : npcs.values()) if (n.pad() >= 0) taken.add(n.pad());
        for (HubNpc n : List.copyOf(npcs.values())) {
            if (n.hidden() || n.pad() != HubNpc.RESTING || !available(n)) continue;
            int pad = free(taken);
            if (pad >= pads.size()) break;
            keep(n.house(pad(pad), pad));
        }
        if (!settings.getBoolean("hub.auto-npcs")) return;
        for (WorldsModule.Door d : first.values()) {
            // The world's own figure takes the place of the one its module has without the worlds module.
            HubNpc twin = d.kind().equals("survival") || skyKind(d.kind()) ? null : npcs.get(d.kind());
            if (twin != null && twin.pad() != -1) forget(d.kind());
        }
        // A closed first world has no way back to it, unless there is another of its kind.
        if (worlds.closed("survival") && npcs.containsKey("survival")) forget("survival");
        for (Mode m : wanted()) {
            HubNpc there = npcs.get(m.id());
            if (there != null) {
                String was = bare(there.name());
                if (m.id().equals("skyblock") && !was.equals(m.name()) && Set.of("Skyblock", "One Block").contains(was)) {
                    keep(there.name(there.name().replace(was, m.name())).about(m.about()));
                } else if (there.about().equals("Back to where you were")) {
                    keep(there.about(m.about()));
                }
                continue;
            }
            int pad = free(taken);
            if (pad >= pads.size()) break; // the compass still leads to the rest
            keep(figure(m, pads.get(pad).colour(), pad(pad), pad));
        }
        if (!npcs.containsKey(PARKOUR) && settings.getBoolean("hub.parkour")) {
            keep(new HubNpc(PARKOUR, "frog", HubAction.parse(PARKOUR), "§b§l" + Msg.tr(null, "Endless Parkour"), "The way never ends. How far can you get?",
                    parkourFigure(), -1, false));
        }
    }

    private static HubNpc figure(Mode m, String colour, SavedLocation at, int pad) {
        return new HubNpc(m.id(), m.look(), HubAction.parse(m.action()), CHAT.get(colour) + "§l" + Msg.tr(null, m.name()), m.about(), at, pad, false);
    }

    /** The first open world of every kind; it stands for all of them. */
    private Map<String, WorldsModule.Door> first() {
        Map<String, WorldsModule.Door> first = new java.util.LinkedHashMap<>();
        for (WorldsModule.Door d : worlds.doors()) if (worlds.works(d.id())) first.putIfAbsent(d.kind(), d);
        return first;
    }

    /** Every game mode that can be played here right now. */
    private List<Mode> wanted() {
        List<Mode> wanted = new ArrayList<>(MODES);
        boolean closed = worlds.closed("survival");
        int at = 1;
        for (WorldsModule.Door d : first().values()) {
            if (skyKind(d.kind())) continue;
            if (d.kind().equals("survival") && !closed) continue;
            wanted.removeIf(m -> m.id().equals(d.kind()));
            wanted.add(Math.min(at++, wanted.size()), new Mode(DOOR + d.id(), null, "world " + d.world(), d.look(), d.icon(), d.name(), d.about()));
        }
        if (closed) wanted.removeIf(m -> m.id().equals("survival"));
        wanted.removeIf(m -> m.id().equals(MINIGAMES) ? !anyGame.getAsBoolean() || open("duels") : m.module() != null && !on(m.module()) && !(m.id().equals("skyblock") && !family().isEmpty()));
        return wanted;
    }

    private static int free(Set<Integer> taken) {
        int pad = 0;
        while (taken.contains(pad)) pad++;
        taken.add(pad);
        return pad;
    }

    /** Where a figure stands: on the terrace, or in a half circle before the place where players arrive in an own lobby. */
    private SavedLocation pad(int n) {
        if (!own) return at(HubPlan.pads().get(n));
        HubPlan.Pad p = HubPlan.pads().get(n);
        double turn = Math.toRadians(hub.yaw() + 180);
        double x = (p.x() - HubPlan.SPAWN.x()) * 0.7;
        double z = (p.z() - HubPlan.SPAWN.z()) * 0.7;
        SavedLocation at = new SavedLocation(hub.world(), hub.x() + x * Math.cos(turn) - z * Math.sin(turn), hub.y(), hub.z() + x * Math.sin(turn) + z * Math.cos(turn), p.yaw() + hub.yaw() + 180, 0);
        Location floor = at.toLocation();
        // On the floor, when there is one near the height players arrive at.
        for (int up : new int[] {0, 1, -1, 2, -2, 3, -3}) {
            if (floor != null && SafeLocation.isSafe(floor.clone().add(0, up, 0))) return new SavedLocation(at.world(), at.x(), Math.floor(at.y()) + up, at.z(), at.yaw(), 0);
        }
        return at;
    }

    private SavedLocation parkourFigure() {
        if (!own || plate == null) return at(HubPlan.PARKOUR_FIGURE);
        return new SavedLocation(plate.world(), plate.x() + 1.5, plate.y(), plate.z() + 0.5, hub.yaw() + 180, 0);
    }

    /** Some blocks forward from a place, on the same height. */
    private static org.bukkit.util.Vector front(SavedLocation from, double far) {
        double yaw = Math.toRadians(from.yaw());
        return new org.bukkit.util.Vector(-Math.sin(yaw) * far, 0, Math.cos(yaw) * far);
    }

    /** Puts all figures that nobody moved where they belong now, without gaps. */
    private void arrange() {
        List<HubNpc> mine = npcs.values().stream().filter(n -> n.pad() >= 0 && !n.hidden()).sorted(java.util.Comparator.comparingInt(HubNpc::pad)).toList();
        for (int i = 0; i < mine.size(); i++) {
            HubNpc n = mine.get(i);
            keep(new HubNpc(n.id(), n.look(), n.action(), n.name(), n.about(), pad(i), i, false));
        }
    }

    private void forget(String id) {
        npcs.remove(id);
        db.async(() -> store.delete(id));
    }

    private void keep(HubNpc n) {
        npcs.put(n.id(), n);
        db.async(() -> store.save(n));
    }

    static String colours(String text) {
        return text.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
    }

    // ---- where a click leads

    private void act(Player p, HubNpc n) {
        if (!p.hasPermission(USE)) {
            Msg.err(p, "You don't have permission.");
            return;
        }
        if (closed(n)) {
            Msg.err(p, "That is closed right now.");
            return;
        }
        List<WorldsModule.Door> group = group(n);
        if (group.size() > 1) {
            choose(p, n, group);
            return;
        }
        if (!group.isEmpty()) {
            worlds.go(p, group.get(0).id());
            return;
        }
        switch (n.action().kind()) {
            case SURVIVAL -> back(p);
            case WORLD -> {
                World w = Bukkit.getWorld(n.action().value());
                String no = busy.apply(p);
                if (no != null) Msg.err(p, no);
                else teleports.teleport(p, w.getSpawnLocation().add(0.5, 0, 0.5), "hub", w.getName(), true, null);
            }
            case GAME -> p.performCommand("arena join " + n.action().value());
            case GAMES -> p.performCommand("games");
            case PARKOUR -> startParkour(p);
            case COMMAND -> {
                // Commands of a mode that is played in some of the worlds don't work in the lobby: go there first.
                Mode m = mode(n.id());
                String there = m == null || m.module() == null || !WorldsModule.perWorld(m.id()) ? null : worlds.where(m.module());
                if (there != null) worlds.go(p, there);
                else p.performCommand(n.action().value());
            }
        }
    }

    /** The worlds of a mode that has several. */
    private void choose(Player p, HubNpc n, List<WorldsModule.Door> group) {
        Line line = Line.of(group.get(0).kind());
        MenuManager.pushItems(p, modes(n.name(), () -> group.stream().map(d -> new Tile(line, icon(d.icon()), d.name(), d.about(), worlds.online(d.id()), to -> {
            MenuManager.close(to);
            if (to.hasPermission(USE) && !inMatch.test(to)) worlds.go(to, d.id());
        })).toList()));
    }

    private static Material icon(String name) {
        Material icon = Material.matchMaterial(name);
        return icon == null || !icon.isItem() ? Material.GRASS_BLOCK : icon;
    }

    /** A chest with a line for each kind of mode, in its colour. */
    private MenuManager.Page modes(String title, Supplier<List<Tile>> source) {
        return player -> {
            List<Tile> all = source.get();
            if (all.size() <= HubChoice.PER_LINE) return few(player, title, all);
            List<List<Tile>> lines = new ArrayList<>();
            for (Line l : Line.values()) lines(all.stream().filter(t -> t.line() == l).toList(), lines);
            boolean mixed = lines.size() > HubChoice.LINES;
            if (mixed) {
                lines.clear();
                lines(all, lines);
            }
            int shown = Math.min(HubChoice.LINES, lines.size());
            MenuManager.Menu menu = new MenuManager.Menu(title, HubChoice.rows(shown));
            for (int i = 0; i < shown; i++) {
                List<Tile> line = lines.get(i);
                int row = HubChoice.row(i, shown) * 9;
                int[] columns = HubChoice.columns(line.size());
                for (int n = 0; n < line.size(); n++) {
                    put(menu, row + columns[n], player, line.get(n));
                }
                if (mixed) continue;
                for (int edge : new int[] {row, row + 8}) menu.set(edge, Items.make(line.get(0).line().pane, line.get(0).line().colour + line.get(0).line().label), null);
            }
            menu.fill(Material.BLACK_STAINED_GLASS_PANE);
            return menu;
        };
    }

    private static void put(MenuManager.Menu menu, int slot, Player player, Tile t) {
        List<String> lore = new ArrayList<>();
        for (String part : com.mcserver.discordbot.game.gui.LoreWrap.wrap(Msg.tr(player, t.about()), 36)) if (!part.isEmpty()) lore.add("§7" + part);
        if (t.playing() > 0) lore.add("§e" + Msg.tr(player, t.playing() + " playing"));
        menu.set(slot, Items.make(t.icon(), 1, t.line().colour + "§l" + t.name(), lore), e -> t.click().accept(player));
    }

    /** One line, every mode between two panes in the colour of its kind. */
    private static MenuManager.Menu few(Player player, String title, List<Tile> all) {
        MenuManager.Menu menu = new MenuManager.Menu(title, 4);
        List<Tile> sorted = all.stream().sorted(java.util.Comparator.comparing(Tile::line)).toList();
        int[] columns = HubChoice.columns(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            Tile t = sorted.get(i);
            put(menu, 9 + columns[i], player, t);
            for (int slot : new int[] {columns[i], 18 + columns[i]}) menu.set(slot, Items.make(t.line().pane, t.line().colour + t.line().label), null);
        }
        menu.fill(Material.BLACK_STAINED_GLASS_PANE);
        return menu;
    }

    private static void lines(List<Tile> tiles, List<List<Tile>> out) {
        for (int i = 0; i < tiles.size(); i += HubChoice.PER_LINE) out.add(tiles.subList(i, Math.min(tiles.size(), i + HubChoice.PER_LINE)));
    }

    private void startParkour(Player p) {
        if (!atHub(p.getLocation())) {
            Msg.err(p, "Go to the hub first: /hub");
            return;
        }
        String no = busy.apply(p);
        perks.still(p);
        if (no == null) no = parkour.start(p);
        if (no != null) Msg.err(p, no);
    }

    /** Where a player goes from the hub: their last place, or the server's spawn. */
    private Location way(SavedLocation last) {
        Location to = last == null || last.world().equals(ModeWorlds.hub()) ? null : last.toLocation();
        to = to == null ? null : ground(to);
        if (to == null) to = spawn.get();
        return to.getWorld() != null && !atHub(to) ? to : Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
    }

    /** Whoever left in mid-air comes back on the ground below; null when only the void or lava is there. Swimmers go on swimming. */
    private static Location ground(Location at) {
        Location safe = SafeLocation.adjust(at);
        if (safe != null) return safe;
        Block b = at.getBlock();
        if (!b.isPassable() || b.isLiquid()) return b.getType() == Material.LAVA ? null : at;
        while (b.isPassable() && !b.isLiquid()) {
            if (b.getY() <= at.getWorld().getMinHeight()) return null;
            b = b.getRelative(0, -1, 0);
        }
        if (b.getType() == Material.LAVA) return null;
        Location to = at.clone();
        to.setY(b.getY() + 1);
        return to;
    }

    private void back(Player p) {
        if (!atHub(p.getLocation())) {
            Msg.info(p, "You are not at the hub.");
            return;
        }
        Tasks.db(plugin, db, () -> store.place(p.getUniqueId()), last -> {
            if (!p.isOnline() || inMatch.test(p) || !atHub(p.getLocation())) return;
            String no = busy.apply(p);
            if (no != null) {
                Msg.err(p, no);
                return;
            }
            teleports.cancel(p, null);
            p.setFallDistance(0);
            p.teleportAsync(way(last)).thenAccept(ok -> Tasks.sync(plugin, () -> {
                if (!Boolean.TRUE.equals(ok)) Msg.err(p, "The teleport was blocked.");
            }));
        });
    }

    /** No standing still first: the lobby is where one goes to choose, and it is closed to anyone in a fight. */
    private void go(Player p) {
        go(p, true);
    }

    /** To the lobby without standing still first. Not out of a fight. */
    public void leave(Player p) {
        go(p, true);
    }

    private void go(Player p, boolean atOnce) {
        Location to = hub == null || building ? null : hub.toLocation();
        if (to == null) {
            Msg.err(p, building ? "The hub is being built. Try again in a moment." : "There is no hub yet." + (p.hasPermission(ADMIN) ? " /hub build makes one." : ""));
            return;
        }
        String no = inMatch.test(p) ? "Not during a match. /arena leave takes you out." : busy.apply(p);
        if (no != null) Msg.err(p, no);
        else {
            remember(p, p.getLocation());
            if (!atOnce) teleports.teleport(p, to, "hub", "the hub", false, null);
            else {
                teleports.cancel(p, null);
                p.teleportAsync(to).thenAccept(ok -> Tasks.sync(plugin, () -> {
                    if (!Boolean.TRUE.equals(ok)) Msg.err(p, "The teleport was blocked.");
                }));
            }
        }
    }

    /** Everything that can be played, also what has no figure. */
    private void menu(Player p) {
        MenuManager.openItems(p, modes("Game modes", () -> {
            List<Tile> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Mode m : wanted()) {
                seen.add(m.id());
                HubNpc own = npcs.get(m.id());
                HubNpc n = own != null ? own : figure(m, "white", hub, HubNpc.RESTING);
                WorldsModule.Door d = m.id().startsWith(DOOR) ? door(n) : null;
                out.add(new Tile(Line.of(d == null ? m.id() : d.kind()), icon(m.icon()), bare(n.name()), n.about(), playing(n), to -> click(to, n)));
            }
            if (lobbyParkour()) out.add(new Tile(Line.GAMES, Material.RABBIT_FOOT, "Endless Parkour", "The way never ends. How far can you get?", 0, to -> {
                MenuManager.close(to);
                to.performCommand("parkour");
            }));
            for (HubNpc n : npcs.values()) {
                if (seen.contains(n.id()) || n.hidden() || ours(n.id()) || !available(n)) continue;
                out.add(new Tile(Line.MORE, Material.NAME_TAG, bare(n.name()), n.about(), playing(n), to -> click(to, n)));
            }
            return out;
        }));
    }

    private void click(Player p, HubNpc n) {
        if (group(n).size() < 2) MenuManager.close(p);
        act(p, n);
    }

    private static String bare(String name) {
        return name.replaceAll("§.", "");
    }

    /** Whether the hub made this figure itself. */
    private static boolean ours(String id) {
        return mode(id) != null || id.startsWith(DOOR) || id.equals(PARKOUR);
    }

    /** Staff switch figures on and off, all or one by one. */
    private void switches(Player p) {
        com.mcserver.discordbot.game.gui.Dialogs.Screen screen = com.mcserver.discordbot.game.gui.Dialogs.screen("Lobby figures").columns(2);
        boolean all = settings.getBoolean("hub.figures");
        screen.toggle("All figures", all, by -> {
            if (by.hasPermission(ADMIN)) settings.set("hub.figures", String.valueOf(!all), by.getName());
            switches(by);
        });
        if (all) {
            for (HubNpc n : npcs.values()) {
                if (n.pad() == HubNpc.RESTING || !available(n)) continue;
                screen.toggle(bare(n.name()), !n.hidden(), by -> {
                    if (by.hasPermission(ADMIN)) show(by, n.id(), n.hidden());
                    switches(by);
                });
            }
        }
        screen.open(p);
    }

    private boolean show(CommandSender by, String id, boolean on) {
        HubNpc n = npcs.get(id);
        if (n == null) return false;
        if (n.hidden() == on) {
            // One of the hub's own looks for a free place, because its old one may be taken.
            int pad = on && ours(id) && !id.equals(PARKOUR) ? HubNpc.RESTING : -1;
            keep(new HubNpc(id, n.look(), n.action(), n.name(), n.about(), n.place(), pad, !on));
            if (!on) arrange();
            log(by, on ? "npc.show" : "npc.hide", id);
        }
        return true;
    }

    // ---- /hub

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub)) {
            if (sender.hasPermission(ADMIN)) staff(sender, sub, args);
            else Msg.err(sender, "You don't have permission.");
            return true;
        }
        if (sub.equals("top")) {
            if (parkour.top().isEmpty()) Msg.info(sender, "Nobody has jumped yet.");
            int n = 0;
            for (HubStore.Best b : parkour.top()) Msg.info(sender, ++n + ". §f" + b.name() + " §7" + b.jumps());
            return true;
        }
        if (sub.equals("help") || !(sender instanceof Player p)) {
            Msg.info(sender, "/hub takes you to the hub, /hub back to where you were. Also: /hub menu, /hub parkour, /hub top");
            if (sender.hasPermission(ADMIN)) {
                Msg.info(sender, "Staff: /hub build makes a ready hub, /hub games [duel,sumo,...] builds arenas for it, /hub edit lets you build there. /hub setspawn and /hub setparkour use your own lobby. /hub figures switches them on and off, /hub npc changes them, /hub mob <figure> <mob> picks the mob that stands for a mode, /settings set hub.season <season|auto|off> the decorations.");
            }
            return true;
        }
        switch (sub) {
            case "" -> go(p);
            case "back", "leave" -> back(p);
            case "menu" -> menu(p);
            case PARKOUR -> {
                if (!inMatch.test(p)) startParkour(p);
            }
            default -> Msg.info(p, "/hub takes you to the hub, /hub back to where you were. Also: /hub menu, /hub parkour, /hub top");
        }
        return true;
    }

    private void log(CommandSender by, String action, String detail) {
        audit.record(by.getName(), "hub." + action, "", detail);
    }

    private void staff(CommandSender by, String sub, String[] args) {
        if (building) {
            Msg.err(by, "The hub is being built. Try again in a moment.");
            return;
        }
        switch (sub) {
            case "build" -> {
                if (built) Msg.err(by, "The hub stands already: /hub takes you there. /hub rebuild puts it back as it was at first.");
                else if (store.get("world") == null && ModeWorlds.folderExists(ModeWorlds.hub())) Msg.err(by, "There is already a folder called " + ModeWorlds.hub() + " on the server that Cubora did not make. Move it away first.");
                else build(by, false);
            }
            case "rebuild" -> {
                if (!built) Msg.err(by, "There is no hub yet. /hub build makes one.");
                else if (!confirm.check(by.getName(), sub)) Msg.info(by, "This puts every block of the hub back as it was at first. What you built there is lost. Figures and records stay. Type it again within 30 seconds to confirm.");
                else build(by, true);
            }
            case "games" -> games(by, args);
            case "figures" -> {
                boolean on = args.length == 3 && args[2].equalsIgnoreCase("on");
                if (args.length == 1 && by instanceof Player p) switches(p);
                else if (args.length != 3 || !on && !args[2].equalsIgnoreCase("off")) Msg.info(by, "Usage: /hub figures <figure> on|off. /hub npc list shows them.");
                else if (show(by, args[1].toLowerCase(Locale.ROOT), on)) Msg.ok(by, "Saved.");
                else Msg.err(by, "There is no figure called " + args[1] + ". See /hub npc list.");
            }
            case "npc" -> npc(by, args);
            case "mob" -> {
                if (args.length != 3) {
                    Msg.info(by, "/hub mob <figure> <mob> picks the mob that stands for a mode. /hub npc list shows the figures.");
                } else npc(by, new String[] {"npc", "look", args[1], args[2]});
            }
            default -> {
                if (by instanceof Player p) place(p, sub);
                else Msg.err(by, "Only players can do that: it uses the place where you stand.");
            }
        }
    }

    private void place(Player p, String sub) {
        switch (sub) {
            case "edit" -> {
                if (editing.remove(p.getUniqueId())) Msg.ok(p, "The hub is protected from you again.");
                else {
                    editing.add(p.getUniqueId());
                    Msg.ok(p, "You can build in the hub now. /hub edit again ends it. In creative mode you always can.");
                }
            }
            case "setspawn" -> {
                hub = SavedLocation.of(p.getLocation());
                SavedLocation now = hub;
                db.async(() -> store.put("spawn", Places.write(now)));
                log(p, sub, now.describe());
                Msg.ok(p, "/hub leads here now." + (now.world().equals(ModeWorlds.hub()) ? "" : " This is not the ready-made hub, so protect the place yourself."));
            }
            default -> {
                Location at = p.getLocation().getBlock().getLocation();
                if (!at.getBlock().getType().isAir() && at.getBlock().getType() != Material.LIGHT_WEIGHTED_PRESSURE_PLATE || !at.getBlock().getRelative(0, -1, 0).getType().isSolid()) {
                    Msg.err(p, "Stand on a full block, with nothing where your feet are.");
                    return;
                }
                parkour.stop();
                at.getBlock().setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
                plate = SavedLocation.of(at);
                SavedLocation now = plate;
                db.async(() -> store.put(PARKOUR, Places.write(now)));
                log(p, sub, now.describe());
                Msg.ok(p, "The parkour starts on this plate now. It uses the air from " + JumpCourse.LOW + " to " + (JumpCourse.HIGH + 4) + " blocks above, " + JumpCourse.RADIUS + " blocks to each side.");
            }
        }
    }

    // ---- building

    private World prepareWorld() {
        World world = ModeWorlds.hubWorld();
        if (world == null) return null;
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        boolean day = settings.getBoolean("hub.always-day");
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, !day);
        if (day) world.setTime(6000);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_FIRE_TICK, false);
        world.setGameRule(GameRule.MOB_GRIEFING, false);
        world.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        return world;
    }

    private void build(CommandSender by, boolean again) {
        store.put("world", ModeWorlds.hub());
        World world = prepareWorld();
        if (world == null) {
            Msg.err(by, "The world could not be created (see the server log).");
            return;
        }
        building = true;
        stopDecorating();
        closing.run();
        parkour.stop();
        figures.clear();
        Msg.info(by, "Building the hub. This takes about a minute; the server keeps running.");
        if (!again) {
            world.setTime(6000);
            world.setStorm(false);
            world.setSpawnLocation((int) HubPlan.SPAWN.x(), (int) HubPlan.SPAWN.y(), (int) HubPlan.SPAWN.z());
        }
        ready(world, plan -> put(world, plan, again, () -> built(by, world)));
    }

    /** Works out the hub and makes its chunks in the background, so the server does not wait, and keeps them loaded until the hub stands. */
    private void ready(World world, java.util.function.Consumer<HubPlan> then) {
        List<java.util.concurrent.CompletableFuture<?>> chunks = new ArrayList<>();
        for (int x = HubPlan.MIN_X >> 4; x <= HubPlan.MAX_X >> 4; x++) {
            for (int z = HubPlan.MIN_Z >> 4; z <= HubPlan.MAX_Z >> 4; z++) chunks.add(world.getChunkAtAsync(x, z).thenAccept(c -> c.addPluginChunkTicket(plugin)));
        }
        java.util.concurrent.CompletableFuture<HubPlan> plan = java.util.concurrent.CompletableFuture.supplyAsync(HubPlan::make);
        java.util.concurrent.CompletableFuture.allOf(chunks.toArray(new java.util.concurrent.CompletableFuture<?>[0])).handle((ok, error) -> null).thenCombine(plan, (none, made) -> made)
                .whenComplete((made, error) -> Tasks.sync(plugin, () -> {
                    if (!building) return; // the module was switched off meanwhile
                    if (made != null) {
                        then.accept(made);
                        return;
                    }
                    building = false;
                    world.removePluginChunkTickets(plugin);
                    plugin.getLogger().warning("The hub could not be planned: " + error);
                }));
    }

    /** Builds from the bottom up, a little every tick. With {@code again} what stands there and is not in the plan goes. */
    private void put(World world, HubPlan plan, boolean again, Runnable done) {
        Map<String, BlockData> known = new HashMap<>();
        BukkitTask[] task = new BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
            private int x = HubPlan.MIN_X;
            private int y = HubPlan.MIN_Y;
            private int z = HubPlan.MIN_Z;

            @Override
            public void run() {
                long until = System.nanoTime() + BUILD_TIME;
                while (y <= HubPlan.MAX_Y && System.nanoTime() < until) row();
                if (y <= HubPlan.MAX_Y) return;
                task[0].cancel();
                tasks.remove(task[0]);
                done.run();
            }

            private void row() {
                for (x = HubPlan.MIN_X; x <= HubPlan.MAX_X; x++) {
                    String name = plan.at(x, y, z);
                    if (name == null) {
                        if (again && !world.getBlockAt(x, y, z).getType().isAir()) world.getBlockAt(x, y, z).setType(Material.AIR, false);
                        continue;
                    }
                    BlockData data = known.computeIfAbsent(name, HubModule.this::block);
                    if (!again || !world.getBlockAt(x, y, z).getBlockData().equals(data)) world.getBlockAt(x, y, z).setBlockData(data, false);
                }
                if (++z > HubPlan.MAX_Z) {
                    z = HubPlan.MIN_Z;
                    y++;
                }
            }
        }, 1, 1);
        tasks.add(task[0]);
    }

    // ---- the seasons

    private void stopDecorating() {
        decoration++;
        working = false;
        if (decorating != null) {
            decorating.cancel();
            tasks.remove(decorating);
            decorating = null;
        }
    }

    /** Puts up the decorations of the season that is wanted now, and takes down those of any other. */
    private void decorate() {
        if (!built || building || working) return;
        HubSeasons.Season wanted = HubSeasons.of(settings.get("hub.season"), java.time.LocalDate.now());
        String key = wanted == null ? "off" : wanted.name().toLowerCase(Locale.ROOT);
        if (key.equals(season) || Bukkit.getWorld(ModeWorlds.hub()) == null) return;
        working = true;
        int mine = decoration;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            HubPlan plan = HubPlan.make();
            return Map.entry(HubSeasons.all(plan), wanted == null ? Map.<HubSeasons.Spot, String>of() : HubSeasons.decorations(plan, wanted));
        }).whenComplete((made, error) -> Tasks.sync(plugin, () -> {
            World world = Bukkit.getWorld(ModeWorlds.hub());
            if (mine != decoration) return;
            if (made == null || world == null) {
                working = false;
                if (error != null) plugin.getLogger().warning("The decorations could not be planned: " + error);
                return;
            }
            var spots = made.getKey().entrySet().iterator();
            decorating = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                long until = System.nanoTime() + BUILD_TIME / 2;
                while (spots.hasNext() && System.nanoTime() < until) {
                    var spot = spots.next();
                    change(world, spot.getKey(), spot.getValue(), made.getValue().get(spot.getKey()));
                }
                if (spots.hasNext()) return;
                stopDecorating();
                season = key;
                db.async(() -> store.put("season", key));
            }, 1, 1);
            tasks.add(decorating);
        }));
    }

    /** Only where the plan's block or a decoration stands, so what somebody built stays. */
    private void change(World world, HubSeasons.Spot spot, List<String> may, String decoration) {
        String goal = decoration == null ? may.get(0) : decoration;
        Block block = world.getBlockAt(spot.x(), spot.y(), spot.z());
        String now = block.getType().getKey().getKey();
        if (now.equals(base(goal)) || may.stream().noneMatch(one -> base(one).equals(now))) return;
        block.setBlockData(block(goal), false);
    }

    private static String base(String name) {
        int states = name.indexOf('[');
        return states < 0 ? name : name.substring(0, states);
    }

    /** Air for a block this Minecraft version does not know, so one name can't stop the whole hub. */
    private BlockData block(String text) {
        try {
            return Bukkit.createBlockData("minecraft:" + text);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("The hub uses a block this server does not know: " + text);
            return Material.AIR.createBlockData();
        }
    }

    private void built(CommandSender by, World world) {
        building = false;
        world.removePluginChunkTickets(plugin);
        boolean first = !built;
        built = true;
        season = "off"; // every block is as in the plan again
        seconds = 0;
        if (first || hub == null || stands(hub, 0.5, 15.5) || stands(hub, 0.5, 60.5)) hub = at(HubPlan.SPAWN);
        if (first || plate == null || stands(plate, 0, -68) || stands(plate, 0, -84)) plate = villagePlate();
        for (HubNpc n : List.copyOf(npcs.values())) if (n.id().startsWith("game_") && n.pad() >= 0) forget(n.id());
        HubNpc jumper = npcs.get(PARKOUR);
        if (jumper != null && (stands(jumper.place(), 5.5, -15.5) || stands(jumper.place(), 4.5, -17.5) || stands(jumper.place(), -1.5, 56.5)
                || stands(jumper.place(), HubPlan.PARKOUR_FIGURE.x(), HubPlan.PARKOUR_FIGURE.z()))) {
            keep(new HubNpc(PARKOUR, jumper.look(), jumper.action(), jumper.name(), jumper.about(), parkourFigure(), -1, jumper.hidden()));
        }
        arrange();
        // Nobody stays inside a new wall.
        for (Player p : world.getPlayers()) if (atHub(p.getLocation()) && hub.toLocation() != null) p.teleport(hub.toLocation());
        SavedLocation spawnNow = hub;
        SavedLocation plateNow = plate;
        db.async(() -> {
            store.put("spawn", Places.write(spawnNow));
            store.put(PARKOUR, Places.write(plateNow));
            store.put("built", "1");
            store.remove("season");
            store.put("plan", String.valueOf(HubPlan.VERSION));
            store.put("plan-added", String.valueOf(HubPlan.ADDED));
        });
        log(by, first ? "build" : "rebuild", world.getName());
        Msg.ok(by, "The hub is ready.");
        if (by instanceof Player p && p.isOnline() && !atHub(p.getLocation())) go(p);
    }

    private static SavedLocation villagePlate() {
        return new SavedLocation(ModeWorlds.hub(), 0, HubPlan.PARKOUR_Y, HubPlan.PARKOUR_Z, 0, 0);
    }

    /** Whether a place is where the first look of the hub, a floating island, had it. */
    private static boolean stands(SavedLocation at, double x, double z) {
        return at.world().equals(ModeWorlds.hub()) && at.x() == x && at.z() == z;
    }

    /** One arena for every game that can be made without a map, or for those in a list like {@code duel,sumo}, one after the other. */
    private void games(CommandSender by, String[] args) {
        if (!running.test("arenas")) {
            Msg.err(by, "Arenas are switched off: /settings set arenas.enabled on");
            return;
        }
        List<GameKind> wanted = new ArrayList<>();
        boolean listed = false;
        for (String word : Lookup.rest(args, 1).toLowerCase(Locale.ROOT).split("[,\\s]+")) {
            if (word.isEmpty()) continue;
            listed = true;
            GameKind game = GameKind.find(word);
            if (word.equals("bridge") || word.equals("fireball")) { // played in a world of their own, so there is nothing to build
                for (String key : word.equals("bridge") ? List.of("arenas.bridge-duel", "arenas.bridge-practice") : List.of("arenas.fireball-duel")) settings.set(key, "true", by.getName());
                Msg.ok(by, (word.equals("bridge") ? "Bridge" : "Fireball") + " duels are on: /duels");
            } else if (game == null) Msg.err(by, "There is no game called " + word + ", so it is skipped.");
            else if (!Blueprint.has(game)) Msg.err(by, game.label + " needs a map of its own, so it is skipped. See /arena create.");
            else {
                if (!settings.getBoolean(game.settingKey())) settings.set(game.settingKey(), "true", by.getName());
                wanted.add(game);
            }
        }
        if (running.test("worlds")) {
            // The lobby of the duels has a ready map for every game. On the first time the list says what is in it.
            boolean first = !worlds.has("duels");
            for (GameKind g : GameKind.values()) {
                if (first && listed && Blueprint.has(g) && g != GameKind.DUEL && !wanted.contains(g) && settings.getBoolean(g.settingKey())) settings.set(g.settingKey(), "false", by.getName());
            }
            if (first) worlds.createOnly("duels", by);
            else Msg.ok(by, "Every game has its figure in the lobby of the duels: /duels");
            return;
        }
        if (listed && wanted.isEmpty()) return;
        if (!built) {
            Msg.err(by, "There is no hub yet. /hub build makes one.");
            return;
        }
        List<GameKind> todo = new ArrayList<>(arenas.buildable());
        if (listed) todo.retainAll(wanted);
        if (todo.isEmpty()) {
            Msg.info(by, listed ? "These games have an arena already." : "Every game that can be built by itself has an arena.");
            return;
        }
        log(by, "games", String.join(", ", todo.stream().map(GameKind::id).toList()));
        nextGame(by, todo);
    }

    private void nextGame(CommandSender by, List<GameKind> todo) {
        if (todo.isEmpty()) {
            Msg.ok(by, "The arenas are ready. Their figures appear in the hub.");
            return;
        }
        GameKind game = todo.remove(0);
        // Every game has its own place, so one that was deleted can be built again there only when its blocks are gone.
        arenas.buildFor(by, Bukkit.getWorld(ModeWorlds.hub()), game.ordinal() * 80, HubPlan.GROUND, ARENAS_Z, game, () -> nextGame(by, todo));
    }

    // ---- figures

    private void npc(CommandSender by, String[] args) {
        String what = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String id = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 3);
        HubNpc n = npcs.get(id);
        if (n != null && n.hidden()) n = null;
        if (what.equals("list")) {
            if (npcs.values().stream().allMatch(HubNpc::hidden)) Msg.info(by, "There are no figures.");
            for (HubNpc one : npcs.values()) if (!one.hidden()) Msg.info(by, "§f" + one.id() + "§7: " + one.look() + ", " + one.action().text() + ", " + one.place().describe());
            return;
        }
        if (!NPC.contains(what) || id.isEmpty() || !Names.isValid(id) || text.isEmpty() && !what.equals("move") && !what.equals("delete") && !what.equals("about")) {
            Msg.info(by, "/hub npc create <name> <mob> <action> puts a figure where you stand. Also: list, move <name>, look <name> <mob>, name <name> <text>, about <name> <text>, action <name> <action>, delete <name>.");
            Msg.info(by, "Actions: survival, world <world>, game <game>, games, parkour, command <command>. Players run a command themselves, with their own permissions.");
            return;
        }
        if (n == null && !what.equals("create")) {
            Msg.err(by, "There is no figure called " + id + ". See /hub npc list.");
            return;
        }
        HubNpc now;
        switch (what) {
            case "create" -> {
                HubAction action = HubAction.parse(Lookup.rest(args, 4));
                if (n != null) {
                    Msg.err(by, "There is already a figure called " + id + ".");
                    return;
                }
                if (!(by instanceof Player p)) {
                    Msg.err(by, "Only players can do that: it uses the place where you stand.");
                    return;
                }
                if (HubFigures.look(args[3]) == null || action == null) {
                    Msg.err(by, HubFigures.look(args[3]) == null ? "There is no mob called " + args[3] + " that can stand here." : "Write what a click does: " + String.join(", ", HubAction.WORDS) + ".");
                    return;
                }
                now = new HubNpc(id, args[3].toLowerCase(Locale.ROOT), action, "§b§l" + args[2], "", SavedLocation.of(p.getLocation()), -1, false);
            }
            case "move" -> {
                if (!(by instanceof Player p)) {
                    Msg.err(by, "Only players can do that: it uses the place where you stand.");
                    return;
                }
                now = n.place(SavedLocation.of(p.getLocation()));
            }
            case "look" -> {
                if (HubFigures.look(text) == null) {
                    Msg.err(by, "There is no mob called " + text + " that can stand here.");
                    return;
                }
                now = n.look(text.toLowerCase(Locale.ROOT));
            }
            case "name" -> now = n.name(colours(text));
            case "about" -> now = n.about(colours(text));
            case "action" -> {
                HubAction action = HubAction.parse(text);
                if (action == null) {
                    Msg.err(by, "Write what a click does: " + String.join(", ", HubAction.WORDS) + ".");
                    return;
                }
                now = n.action(action);
            }
            default -> {
                log(by, "npc.delete", id);
                // One that the hub made itself would come back, so it is only hidden.
                if (ours(id)) keep(n.hide());
                else {
                    npcs.remove(id);
                    db.async(() -> store.delete(id));
                }
                Msg.ok(by, "Removed " + id + ".");
                return;
            }
        }
        keep(now);
        log(by, "npc." + what, id + " " + text);
        Msg.ok(by, "Saved " + id + ".");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean staff = sender.hasPermission(ADMIN);
        if (args.length == 1) {
            List<String> out = new ArrayList<>(List.of("back", "menu", PARKOUR, "top", "help"));
            if (staff) out.addAll(STAFF);
            return Lookup.matching(out, args);
        }
        if (staff && args[0].equalsIgnoreCase("games")) {
            if (args.length != 2) return List.of();
            // The last word of a comma list.
            String before = args[1].substring(0, args[1].lastIndexOf(',') + 1);
            List<String> kinds = new ArrayList<>(java.util.Arrays.stream(GameKind.values()).filter(Blueprint::has).map(GameKind::id).toList());
            kinds.addAll(List.of("bridge", "fireball"));
            return Lookup.matching(kinds.stream().map(k -> before + k).toList(), args);
        }
        if (staff && args[0].equalsIgnoreCase("figures")) {
            if (args.length == 2) return Lookup.matching(new ArrayList<>(npcs.keySet()), args);
            return args.length == 3 ? Lookup.matching(List.of("on", "off"), args) : List.of();
        }
        if (staff && args[0].equalsIgnoreCase("mob")) {
            if (args.length == 2) return Lookup.matching(npcs.values().stream().filter(n -> !n.hidden()).map(HubNpc::id).toList(), args);
            return args.length == 3 ? Lookup.matching(HubFigures.looks(), args) : List.of();
        }
        if (!staff || !args[0].equalsIgnoreCase("npc")) return List.of();
        String what = args[1].toLowerCase(Locale.ROOT);
        if (args.length == 2) return Lookup.matching(NPC, args);
        if (args.length == 3) return what.equals("create") || what.equals("list") ? List.of() : Lookup.matching(npcs.values().stream().filter(n -> !n.hidden()).map(HubNpc::id).toList(), args);
        if (args.length == 4 && (what.equals("create") || what.equals("look"))) return Lookup.matching(HubFigures.looks(), args);
        int action = what.equals("create") ? 5 : what.equals("action") ? 4 : 0;
        if (args.length == action) return Lookup.matching(HubAction.WORDS, args);
        if (action > 0 && args.length == action + 1) {
            if (args[action - 1].equalsIgnoreCase("game")) return Lookup.matching(java.util.Arrays.stream(GameKind.values()).map(GameKind::id).toList(), args);
            if (args[action - 1].equalsIgnoreCase("world")) return Lookup.matching(Bukkit.getWorlds().stream().map(World::getName).toList(), args);
        }
        return List.of();
    }
}
