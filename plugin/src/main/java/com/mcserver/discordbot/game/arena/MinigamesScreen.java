package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.sheep.SheepModule;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/** {@code /games}: everything on this server that can be played right now, one click away. Main thread only. */
public final class MinigamesScreen implements CommandExecutor {

    /** One button. */
    private record Game(String name, String about, Material icon, int playing, int waiting, Consumer<Player> play) { }

    private static final String COURSE = "Parkour";

    private final ArenasModule arenas;
    private final SheepModule sheep;
    private final Predicate<String> running;
    private final BiPredicate<World, String> off;
    private final BooleanSupplier parkour;
    private final IntSupplier jumping;
    private final Predicate<Player> builder;

    /**
     * @param running whether a module runs
     * @param off     whether a module is off in a world
     * @param parkour whether there is a parkour to go to
     * @param jumping how many are on it
     * @param builder may build the arenas, and there is a lobby to put them beside
     */
    public MinigamesScreen(ArenasModule arenas, SheepModule sheep, Predicate<String> running, BiPredicate<World, String> off, BooleanSupplier parkour, IntSupplier jumping,
                           Predicate<Player> builder) {
        this.arenas = arenas;
        this.sheep = sheep;
        this.running = running;
        this.off = off;
        this.parkour = parkour;
        this.jumping = jumping;
        this.builder = builder;
    }

    /** Whether there is anything to play for this player, or, with null, for anybody. */
    public boolean anything(Player p) {
        return !games(p).isEmpty();
    }

    /** Whether there is more to play than the parkour, which has a place of its own in the lobby. */
    public boolean any() {
        return games(null).stream().anyMatch(g -> !g.name().equals(COURSE));
    }

    /** How many play something or wait for it. */
    public int playing() {
        return games(null).stream().filter(g -> !g.name().equals(COURSE)).mapToInt(g -> g.playing() + g.waiting()).sum();
    }

    private static boolean may(Player p, String permission) {
        return p == null || p.hasPermission(permission);
    }

    private List<Game> games(Player p) {
        List<Game> out = new ArrayList<>();
        boolean fights = running.test("arenas") && may(p, ArenasModule.PLAY);
        Duels duels = arenas.duels();
        if (fights && duels.any()) {
            out.add(new Game("1v1", "One against one: Sword, Crystal, UHC, Bridge and more. Choose a kit and an opponent.", Material.DIAMOND_SWORD,
                    arenas.playing(GameKind.DUEL) + duels.playing(), duels.waiting() + arenas.waiting(GameKind.DUEL), v -> duels.open(v, null, this::open)));
        }
        if (parkour.getAsBoolean() && may(p, "cubora.hub")) {
            out.add(new Game(COURSE, "Jump from block to block, alone or against a friend.", Material.FEATHER, jumping.getAsInt(), 0, v -> v.performCommand("parkour")));
        }
        if (fights && duels.practises()) {
            out.add(new Game("Bridge practice", "Build across as fast as you can, on your own.", Material.OAK_PLANKS, 0, 0, v -> v.performCommand("duels practice")));
        }
        if (running.test("sheep") && may(p, SheepModule.USE) && (p == null || !off.test(p.getWorld(), "sheep"))) {
            boolean in = p != null && sheep.joined(p);
            out.add(new Game("Hide among the sheep", in ? "You are in. Click to start the round or to leave." : "Look like a sheep and don't get found.", Material.WHITE_WOOL,
                    sheep.roundRunning() ? sheep.joinedCount() : 0, sheep.roundRunning() ? 0 : sheep.joinedCount(), in ? this::flock : v -> v.performCommand("sheep join")));
        }
        if (fights) {
            for (GameKind g : GameKind.values()) {
                if (g == GameKind.DUEL && duels.any() || arenas.openFor(g).stream().allMatch(arenas::reserved)) continue;
                out.add(new Game(g == GameKind.PARKOUR ? "Parkour race" : g.label, g.how, Material.valueOf(g.icon), arenas.playing(g), arenas.waiting(g), v -> v.performCommand("arena join " + g.id())));
            }
        }
        return out;
    }

    static String label(String name, int playing, int waiting) {
        if (playing + waiting == 0) return name;
        return name + " (" + (playing > 0 ? playing + " playing" : "") + (playing > 0 && waiting > 0 ? ", " : "") + (waiting > 0 ? waiting + " waiting" : "") + ")";
    }

    public void open(Player p) {
        List<Game> games = games(p);
        boolean arena = false;
        for (GameKind g : GameKind.values()) if (!arenas.openFor(g).isEmpty()) arena = true;
        boolean build = !arena && builder.test(p) && running.test("arenas") && !arenas.buildable().isEmpty();
        if (games.isEmpty() && !build) {
            Msg.info(p, "There is nothing to play right now.");
            return;
        }
        Dialogs.Screen screen = Dialogs.screen("Duels").columns(games.size() > 3 ? 2 : 1);
        String waits = running.test("arenas") ? arenas.waitsFor(p) : null;
        if (waits != null) {
            screen.text("You wait for: " + waits);
            screen.button("Stop waiting", null, Material.BARRIER, v -> {
                arenas.stopWaiting(v);
                open(v);
            });
        }
        for (Game g : games) screen.button(label(g.name(), g.playing(), g.waiting()), g.about(), g.icon(), g.play());
        if (build) {
            screen.button("Build the arenas", "Makes a ready arena for Sumo, Spleef, TNT Run and every other game that needs none of your own.", Material.BRICKS, v -> v.performCommand("hub games"));
        }
        screen.open(p);
    }

    private void flock(Player p) {
        Dialogs.Screen screen = Dialogs.screen("Hide among the sheep").text(sheep.joinedCount() + " waiting");
        if (p.hasPermission(SheepModule.MANAGE) && sheep.startProblem(p) == null) screen.button("Start", "Stand on open, flat ground.", Material.LIME_DYE, v -> v.performCommand("sheep start"));
        else if (!sheep.roundRunning()) screen.text("Staff start the round once there are two players.");
        screen.button("Leave", Material.BARRIER, v -> v.performCommand("sheep leave")).back(this::open).open(p);
    }

    /** @param way takes a player to the lobby of the duels; false when there is none or they are there already */
    public void lobby(Predicate<Player> way) {
        lobby = way;
    }

    private Predicate<Player> lobby = p -> false;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p) {
            if (!lobby.test(p)) open(p);
        }
        else Msg.err(sender, "Only players can do this.");
        return true;
    }
}
