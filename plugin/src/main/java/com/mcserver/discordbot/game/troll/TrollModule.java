package com.mcserver.discordbot.game.troll;

import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The {@code troll} module: harmless pranks for whoever runs the server, {@code /troll <player> <prank>}. Nothing is damaged, given or taken for good, and whatever moves a player leaves them on safe ground.
 * Main thread only.
 */
public final class TrollModule implements Listener, CommandExecutor, TabCompleter {

    /** Nobody has it unless it is given, not even operators; see {@link #may}. */
    public static final String USE = "cubora.troll";
    /** Who has this can't be pranked. Nobody has it unless it is given. */
    public static final String EXEMPT = "cubora.troll.exempt";

    /** Names after which a prank is played on everyone who may be pranked, or drawn by chance. */
    private static final String EVERYONE = "everyone";
    private static final String RANDOM = "random";
    private static final int TICKS = 20;
    private static final int SPINS = 25;
    private static final Map<String, String> SOUNDS = Map.ofEntries(
            Map.entry("creeper", "entity.creeper.primed"),
            Map.entry("tnt", "entity.tnt.primed"),
            Map.entry("ghast", "entity.ghast.scream"),
            Map.entry("enderman", "entity.enderman.stare"),
            Map.entry("cave", "ambient.cave"),
            Map.entry("door", "entity.zombie.attack_wooden_door"),
            Map.entry("pig", "entity.pig.ambient"),
            Map.entry("goat", "entity.goat.screaming.ambient"),
            Map.entry("burp", "entity.player.burp"),
            Map.entry("no", "entity.villager.no"),
            Map.entry("warden", "entity.warden.nearby_closest"));
    private static final List<String> SOUND_NAMES = SOUNDS.keySet().stream().sorted().toList();

    private final Plugin plugin;
    private final SettingsService settings;
    private final AuditLog audit;
    private final Function<Player, String> busy;
    private boolean on;
    private final Random random = new Random();
    private final Acts acts;
    private final Pranks pranks;
    private final Map<UUID, Long> last = new HashMap<>();

    /** @param busy why a player must be left alone right now, or null */
    public TrollModule(Plugin plugin, SettingsService settings, AuditLog audit, Function<Player, String> busy) {
        this.plugin = plugin;
        this.settings = settings;
        this.audit = audit;
        this.busy = busy;
        this.acts = new Acts(plugin, p -> busy.apply(p) != null);
        this.pranks = new Pranks(plugin, acts);
    }

    /** Listens for this module. */
    public Listener pranks() {
        return pranks;
    }

    /**
     * Only whoever runs the server, and whom they allow. Without a name in "groups.owner" every operator counts as the
     * one who runs it.
     */
    private boolean may(CommandSender who) {
        if (rules(who) || who.hasPermission(USE)) return true;
        return who instanceof Player p && allowed().stream().anyMatch(p.getName()::equalsIgnoreCase);
    }

    private boolean rules(CommandSender who) {
        if (!(who instanceof Player p)) return who.isOp();
        String owner = settings.get("groups.owner").trim();
        return owner.isEmpty() ? p.isOp() : owner.equalsIgnoreCase(p.getName());
    }

    private List<String> allowed() {
        return java.util.Arrays.stream(settings.get("troll.allowed").split("[, ]+")).filter(name -> !name.isEmpty()).toList();
    }

    private void allow(CommandSender sender, String name, boolean yes) {
        if (!rules(sender)) {
            Msg.err(sender, "Only the owner of the server can do that.");
            return;
        }
        if (!name.matches("[.A-Za-z0-9_]{1,17}")) {
            Msg.err(sender, "That is not a Minecraft name.");
            return;
        }
        List<String> now = new ArrayList<>(allowed());
        now.removeIf(name::equalsIgnoreCase);
        if (yes) now.add(name);
        try {
            settings.set("troll.allowed", String.join(", ", now), sender.getName());
        } catch (IllegalArgumentException e) {
            Msg.err(sender, e.getMessage());
            return;
        }
        Msg.ok(sender, yes ? name + " can troll now." : name + " can not troll any more.");
    }

    public void start() {
        on = true;
    }

    public void stop() {
        on = false;
        stopAll();
    }

    private void stopAll() {
        for (Player p : Bukkit.getOnlinePlayers()) HiddenItems.giveBack(p);
        acts.endAll();
        pranks.stop();
        last.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!may(sender)) {
            Msg.err(sender, "Only the owner can troll, and whom they allow with /troll allow <name>.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) choosePlayer(player);
            else usage(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("stop") && args.length == 1) {
            stopAll();
            Msg.ok(sender, "All pranks stopped.");
            return true;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("allow") || args[0].equalsIgnoreCase("deny"))) {
            allow(sender, args[1], args[0].equalsIgnoreCase("allow"));
            return true;
        }
        if (args[0].equalsIgnoreCase(EVERYONE)) {
            if (args.length == 1) usage(sender);
            else everyone(sender, args[1], args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : null);
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target != null && sender instanceof Player player && !player.canSee(target)) target = null;
        if (target == null) {
            Msg.err(sender, "No player called '" + args[0] + "' is online.");
        } else if (args.length == 1) {
            if (sender instanceof Player player) chooseMood(player, target);
            else usage(sender);
        } else if (args[1].equalsIgnoreCase("stop")) {
            cancel(target.getUniqueId());
            Msg.ok(sender, "Stopped.");
        } else {
            Prank prank = prank(args[1]);
            if (prank == null) {
                usage(sender);
                return true;
            }
            String problem = play(sender, target, prank, args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : null);
            if (problem == null) Msg.ok(sender, "Pranked " + target.getName() + ": " + prank.label() + ".");
            else Msg.err(sender, problem);
        }
        return true;
    }

    private Prank prank(String word) {
        if (!word.equalsIgnoreCase(RANDOM)) return Prank.find(word);
        List<Prank> all = java.util.Arrays.stream(Prank.values()).filter(one -> settings.getBoolean(one.key())).toList();
        return all.isEmpty() ? null : all.get(random.nextInt(all.size()));
    }

    /** Everyone but whoever does it. */
    private void everyone(CommandSender sender, String word, String which) {
        if (word.equalsIgnoreCase("stop")) {
            stopAll();
            Msg.ok(sender, "All pranks stopped.");
            return;
        }
        int count = 0;
        String problem = "Nobody else is online.";
        for (Player target : List.copyOf(Bukkit.getOnlinePlayers())) {
            if (target == sender || sender instanceof Player player && !player.canSee(target)) continue;
            Prank prank = prank(word);
            if (prank == null) {
                usage(sender);
                return;
            }
            String no = play(sender, target, prank, which);
            if (no == null) count++;
            else problem = no;
        }
        if (count == 0) Msg.err(sender, problem);
        else Msg.ok(sender, "Pranked " + count + (count == 1 ? " player." : " players."));
    }

    private void usage(CommandSender sender) {
        Msg.info(sender, "Usage: /troll <player|everyone> <prank|random|stop>, /troll allow <player>, /troll deny <player>");
        Msg.info(sender, "Pranks: " + String.join(", ", java.util.Arrays.stream(Prank.values()).map(Prank::word).toList()));
    }

    /** Null when it began, or why it did not. */
    private String play(CommandSender sender, Player target, Prank prank, String which) {
        // Asked here, when it happens: a menu may have been open while a permission or a switch changed.
        if (!may(sender) || !on) return "You can't do that now.";
        if (!settings.getBoolean(prank.key())) return "That prank is switched off (" + prank.key() + ").";
        if (!target.isOnline() || target.isDead()) return "Not right now.";
        if (target != sender && target.hasPermission(EXEMPT) || busy.apply(target) != null) return target.getName() + " has to be left alone right now.";
        if (prank == Prank.SOUND && which != null && !SOUNDS.containsKey(which)) return "Sounds: " + String.join(", ", SOUND_NAMES);
        Tune tune = which == null ? Tune.values()[random.nextInt(Tune.values().length)] : Tune.find(which);
        if (prank == Prank.SONG && tune == null) return "Songs: ode, twinkle, birthday";
        UUID uuid = target.getUniqueId();
        long now = System.currentTimeMillis();
        long wait = settings.getInt("troll.cooldown-seconds") * 1000 - (now - last.getOrDefault(uuid, 0L));
        if (wait > 0) return "Give " + target.getName() + " a moment: " + (wait / 1000 + 1) + " s.";
        cancel(uuid);
        String problem = null;
        switch (prank) {
            case SOUND -> sound(target, which == null ? SOUND_NAMES.get(random.nextInt(SOUND_NAMES.size())) : which);
            case SONG -> song(target, tune);
            case LAG -> lag(target);
            case BOOM -> boom(target);
            case SPIN -> spin(target);
            case VANISH -> problem = potatoes(target);
            case LIGHTNING -> lightning(target);
            case CAVE -> cave(target);
            default -> problem = pranks.play(target, prank);
        }
        if (problem != null) return problem;
        last.put(uuid, now);
        audit.record(sender.getName(), "troll." + prank.word(), target.getName(), "");
        return null;
    }

    private void cancel(UUID uuid) {
        acts.end(uuid);
    }

    // ---- the pranks that need nothing of their own; the others are in Pranks

    private void sound(Player p, String name) {
        Location behind = p.getLocation().subtract(p.getLocation().getDirection().setY(0).multiply(3));
        p.playSound(behind, SOUNDS.get(name), SoundCategory.MASTER, 1f, 1f);
    }

    private void song(Player p, Tune tune) {
        int[] at = {0, 0}; // note, ticks until it
        acts.run(p, 1, 60 * TICKS, i -> {
            if (at[1]-- > 0) return;
            if (at[0] >= tune.notes().size()) {
                cancel(p.getUniqueId());
                return;
            }
            Tune.Note note = tune.notes().get(at[0]++);
            p.playSound(p.getLocation(), "block.note_block.harp", SoundCategory.MASTER, 1f, note.pitch());
            at[1] = note.ticks() - 1;
        }, () -> { });
    }

    /** Now and then puts them back where they stood a second ago, which is what a slow connection looks like. */
    private void lag(Player p) {
        Location[] before = {null};
        int[] tick = {0, TICKS + random.nextInt(TICKS)}; // passed, next jump
        acts.run(p, 4, (int) settings.getInt("troll.lag-seconds") * TICKS / 4, i -> {
            tick[0] += 4;
            if (tick[0] >= tick[1]) {
                tick[1] = tick[0] + TICKS + random.nextInt(TICKS);
                Location to = before[0];
                before[0] = null;
                if (to != null && Pranks.standing(p) && to.getWorld() == p.getWorld() && to.distanceSquared(p.getLocation()) < 100 && Pranks.safe(to)) {
                    to.setYaw(p.getLocation().getYaw());
                    to.setPitch(p.getLocation().getPitch());
                    p.teleport(to);
                }
            } else if (before[0] == null && tick[1] - tick[0] <= TICKS && Pranks.standing(p)) {
                before[0] = p.getLocation();
            }
        }, () -> { });
    }

    private void boom(Player p) {
        Location at = p.getLocation();
        p.playSound(at, "entity.generic.explode", SoundCategory.MASTER, 1f, 1f);
        p.spawnParticle(Particle.CLOUD, at.clone().add(0, 1, 0), 120, 1.5, 1, 1.5, 0.15);
        p.spawnParticle(Particle.FLAME, at.clone().add(0, 1, 0), 60, 1, 1, 1, 0.1);
    }

    private void spin(Player p) {
        acts.run(p, 2, SPINS, i -> {
            if (!Pranks.standing(p)) return;
            Location at = p.getLocation();
            at.setYaw(at.getYaw() + 30);
            p.teleport(at);
        }, () -> { });
    }

    /** {@link HiddenItems} keeps the real things safe whatever happens. */
    private String potatoes(Player p) {
        if (!HiddenItems.hide(p)) return p.getName() + " carries nothing.";
        p.getWorld().playSound(p.getLocation(), "entity.item.pickup", SoundCategory.PLAYERS, 1f, 0.5f);
        acts.run(p, (int) settings.getInt("troll.vanish-seconds") * TICKS, 2, i -> { }, () -> HiddenItems.giveBack(p));
        return null;
    }

    /** Only the flash and the thunder: no fire, no damage. */
    private void lightning(Player p) {
        p.getWorld().strikeLightningEffect(p.getLocation().add(random.nextDouble() * 4 - 2, 0, random.nextDouble() * 4 - 2));
    }

    private void cave(Player p) {
        acts.run(p, 12, 12, i -> p.playSound(p.getLocation(), "ambient.cave", SoundCategory.MASTER, 1f, 0.6f + random.nextFloat()), () -> { });
    }

    // ---- menus: who, then what, then which one

    private void choosePlayer(Player staff) {
        Dialogs.Screen screen = Dialogs.screen("Troll whom?").columns(2);
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (staff.canSee(target)) screen.player(target.getName(), target.getName(), null, with(target, this::chooseMood));
        }
        screen.button("Stop all pranks", Material.BARRIER, this::stopFor).open(staff);
    }

    /** What to do with this player when the button is pressed; nothing if they left meanwhile. */
    private static Consumer<Player> with(Player target, BiConsumer<Player, Player> then) {
        UUID id = target.getUniqueId();
        return staff -> {
            Player now = Bukkit.getPlayer(id);
            if (now != null) then.accept(staff, now);
        };
    }

    private void chooseMood(Player staff, Player target) {
        Dialogs.Screen screen = Dialogs.screen("Troll " + target.getName());
        for (Prank.Mood mood : Prank.Mood.values()) {
            screen.button(mood.label(), Material.valueOf(mood.icon()), with(target, (p, now) -> choosePrank(p, now, mood, null)));
        }
        screen.button("Surprise me", Material.ENDER_EYE, with(target, (p, now) -> {
            Prank prank = prank(RANDOM);
            if (prank == null) return;
            tell(p, now, prank, play(p, now, prank, null));
            chooseMood(p, now);
        }));
        screen.button("Stop all pranks", Material.BARRIER, this::stopFor).back(this::choosePlayer).open(staff);
    }

    private static void tell(Player staff, Player target, Prank prank, String problem) {
        if (problem == null) Msg.ok(staff, "Pranked " + target.getName() + ": " + prank.label() + ".");
        else Msg.err(staff, problem);
    }

    private void choosePrank(Player staff, Player target, Prank.Mood mood, String problem) {
        Dialogs.Screen screen = Dialogs.screen("Troll " + target.getName()).columns(2);
        if (problem != null) screen.text("§c" + problem);
        for (Prank prank : Prank.values()) {
            if (prank.mood() != mood || !settings.getBoolean(prank.key())) continue;
            boolean more = prank == Prank.SOUND || prank == Prank.SONG;
            screen.button(prank.label(), prank.description(), Material.valueOf(prank.icon()), with(target, (p, now) -> {
                if (more) chooseWhich(p, now, prank);
                else choosePrank(p, now, mood, play(p, now, prank, null)); // the screen comes back, for the next prank
            }));
        }
        screen.button("Stop all pranks", Material.BARRIER, this::stopFor).back(with(target, this::chooseMood)).open(staff);
    }

    private void chooseWhich(Player staff, Player target, Prank prank) {
        List<String> names = prank == Prank.SOUND ? SOUND_NAMES : java.util.Arrays.stream(Tune.values()).map(Tune::word).toList();
        Dialogs.Screen screen = Dialogs.screen("Which " + prank.word() + "?").columns(3);
        for (String name : names) {
            screen.button(name, prank == Prank.SOUND ? Material.NOTE_BLOCK : Material.JUKEBOX, with(target, (p, now) -> {
                String problem = play(p, now, prank, name);
                if (problem != null) Msg.err(p, problem);
                chooseWhich(p, now, prank);
            }));
        }
        screen.back(with(target, (p, now) -> choosePrank(p, now, prank.mood(), null))).open(staff);
    }

    private void stopFor(Player staff) {
        if (!may(staff)) return;
        stopAll();
        Msg.ok(staff, "All pranks stopped.");
    }

    // ---- events

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancel(event.getPlayer().getUniqueId());
        pranks.left(event.getPlayer());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!may(sender)) return List.of();
        if (args.length == 1) {
            List<String> who = new ArrayList<>(sender instanceof Player player ? Lookup.visibleTo(player) : Lookup.onlineNames());
            who.addAll(List.of(EVERYONE, "allow", "deny", "stop"));
            return Lookup.matching(who, args);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("deny")) return Lookup.matching(allowed(), args);
        if (args.length == 2 && args[0].equalsIgnoreCase("allow")) return Lookup.matching(Lookup.onlineNames(), args);
        if (args.length == 2) {
            List<String> words = new ArrayList<>(java.util.Arrays.stream(Prank.values()).map(Prank::word).toList());
            words.addAll(List.of(RANDOM, "stop"));
            return Lookup.matching(words, args);
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("sound")) return Lookup.matching(SOUND_NAMES, args);
        if (args.length == 3 && args[1].equalsIgnoreCase("song")) return Lookup.matching(java.util.Arrays.stream(Tune.values()).map(Tune::word).toList(), args);
        return List.of();
    }
}
