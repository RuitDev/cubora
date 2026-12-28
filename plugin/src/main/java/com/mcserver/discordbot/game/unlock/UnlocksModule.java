package com.mcserver.discordbot.game.unlock;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.mode.SideGuard;
import com.mcserver.discordbot.game.unlock.Unlocks.Stage;
import com.mcserver.discordbot.game.util.Confirm;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The {@code unlocks} module: better gear unlocks day by day, so nobody is far ahead of friends who can't play all day.
 * {@code /unlocks}. The days count for each game world by itself, from when the module first saw it. Locked gear can't
 * be crafted, worn or used, but is never taken away. Main thread only.
 */
public final class UnlocksModule implements CommandExecutor, TabCompleter {

    public static final String ID = "unlocks";
    private static final String RESTART = "cubora.unlocks.restart";

    private final Plugin plugin;
    private final SettingsService settings;
    private final AuditLog audit;
    private final Predicate<String> off;
    private final Predicate<Player> exempt;
    private final SideGuard guard;
    /** Kept with the overworld: when its days began, in seconds and in its own ticks. */
    private final NamespacedKey began;
    private final NamespacedKey beganTicks;
    private final GearGuard gear = new GearGuard((p, item) -> {
        Stage stage = locked(p, item);
        return stage == null ? null : why(p.getWorld(), stage);
    });
    /** What was open at the last look, for each world. */
    private final Map<String, Set<Stage>> known = new HashMap<>();
    private final Confirm confirm = new Confirm();
    private BukkitTask clock;

    /** @param off whether this feature is off in a world @param exempt who is in a match */
    public UnlocksModule(Plugin plugin, SettingsService settings, AuditLog audit, Predicate<String> off, Predicate<Player> exempt, Function<Player, Location> out) {
        this.plugin = plugin;
        this.settings = settings;
        this.audit = audit;
        this.off = off;
        this.exempt = exempt;
        this.began = new NamespacedKey(plugin, "unlocks_began");
        this.beganTicks = new NamespacedKey(plugin, "unlocks_began_ticks");
        this.guard = new SideGuard(plugin, (w, side) -> {
            Stage stage = side == World.Environment.NETHER ? Stage.NETHER : Stage.END;
            return off.test(w.getName()) || open(w, stage) ? null : why(w, stage);
        }, exempt, out);
    }

    public List<Listener> listeners() {
        return List.of(guard, gear);
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::look, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        gear.clear();
        known.clear();
        confirm.clear();
    }

    // ---- the days

    /** The overworld of the game world that a world belongs to. */
    private static World home(World w) {
        World over = Bukkit.getWorld(w.getName().replaceFirst("_(nether|the_end)$", ""));
        return over == null ? w : over;
    }

    private boolean minecraftDays() {
        return settings.getBoolean("unlocks.minecraft-days");
    }

    private long length() {
        return minecraftDays() ? Unlocks.DAY_TICKS : Unlocks.DAY_SECONDS;
    }

    private static long now() {
        return System.currentTimeMillis() / 1000;
    }

    private void begin(World home) {
        home.getPersistentDataContainer().set(began, PersistentDataType.LONG, now());
        home.getPersistentDataContainer().set(beganTicks, PersistentDataType.LONG, home.getFullTime());
    }

    private long passed(World w) {
        World home = home(w);
        PersistentDataContainer kept = home.getPersistentDataContainer();
        if (!kept.has(began, PersistentDataType.LONG)) begin(home);
        return minecraftDays() ? home.getFullTime() - kept.getOrDefault(beganTicks, PersistentDataType.LONG, 0L) : now() - kept.getOrDefault(began, PersistentDataType.LONG, 0L);
    }

    private long day(World w) {
        return Unlocks.day(passed(w), length());
    }

    /** How long something stays locked from the first day on, in the unit of {@link #passed}, or -1 for ever. */
    private long wait(Stage stage) {
        return Unlocks.wait(settings.getInt(stage.key()), settings.getInt(stage.minutesKey()), length(), minecraftDays() ? Unlocks.MINUTE_TICKS : 60);
    }

    private boolean open(World w, Stage stage) {
        long wait = wait(stage);
        return wait == 0 || wait > 0 && passed(w) >= wait;
    }

    private String when(World w, Stage stage) {
        long wait = wait(stage);
        if (wait < 0) return "locked on this server";
        long left = Math.max(0, wait - passed(w));
        String in = Durations.format(Math.max(60, minecraftDays() ? left / 20 : left));
        return settings.getInt(stage.minutesKey()) > 0 ? "unlocks in " + in : "unlocks on day " + settings.getInt(stage.key()) + ", in " + in;
    }

    private String why(World w, Stage stage) {
        return stage.label + ": " + when(w, stage) + ". Today is day " + day(w) + ". /unlocks shows everything.";
    }

    // ---- what is locked

    /** The stage that keeps a player from using this now, or null. */
    private Stage locked(Player p, ItemStack item) {
        Stage stage = Unlocks.of(item.getType().name());
        if (stage == null || p.hasPermission("cubora.unlocks.bypass")) return null;
        return exempt.test(p) || off.test(p.getWorld().getName()) || open(p.getWorld(), stage) ? null : stage;
    }

    private void look() {
        guard.sweep();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead()) continue;
            gear.undress(p);
            announce(home(p.getWorld()));
        }
    }

    /** Tells everyone in a world once when something unlocks. */
    private void announce(World home) {
        if (off.test(home.getName())) return;
        Set<Stage> now = EnumSet.noneOf(Stage.class);
        for (Stage s : Stage.values()) if (open(home, s)) now.add(s);
        Set<Stage> before = known.put(home.getName(), now);
        if (before == null) return;
        for (Stage s : now) {
            if (before.contains(s)) continue;
            for (Player p : Bukkit.getOnlinePlayers()) if (home(p.getWorld()) == home) Msg.info(p, "Unlocked now: " + s.label + ".");
        }
    }

    // ---- /unlocks

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        World w = sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
        if (off.test(w.getName())) {
            Msg.info(sender, "Nothing is locked in this world.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("restart")) {
            if (!sender.hasPermission(RESTART)) Msg.err(sender, "You don't have permission.");
            else if (sender instanceof Player p && !confirm.check(p.getUniqueId(), "restart")) Msg.info(sender, "Today becomes day 1 in this world, and gear locks again. Type it again within 30 seconds to confirm.");
            else {
                begin(home(w));
                known.remove(home(w).getName());
                audit.record(sender.getName(), "unlocks.restart", home(w).getName(), "");
                Msg.ok(sender, "Today is day 1.");
            }
            return true;
        }
        Msg.info(sender, "Today is day " + day(w) + ".");
        for (Stage s : Stage.values()) Msg.raw(sender, (open(w, s) ? "§a✔ §f" + s.label : "§c✘ §f" + s.label + "§7: " + when(w, s)));
        if (sender.hasPermission(RESTART)) Msg.info(sender, "Change the days in /settings, Gear unlocks by day. /unlocks restart makes today day 1.");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && sender.hasPermission(RESTART) ? Lookup.matching(List.of("restart"), args) : List.of();
    }
}
