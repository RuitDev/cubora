package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.scene.Lobbies;
import com.mcserver.discordbot.game.scene.LobbyWorld;
import com.mcserver.discordbot.game.scene.SceneBuilder;
import com.mcserver.discordbot.game.scene.Stage;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The one lobby for every game that is played in rounds: a figure for each, which says how many play and wait. It
 * stands in the world of the duels, beside their maps, so a match starts without loading another world.
 */
public final class DuelsLobby extends LobbyWorld {

    private static final int Z = 900;

    /** A game somewhere else on the server that the lobby leads to. */
    public record Door(String look, double size, String name, Supplier<String> state, Consumer<Player> go) { }

    private final ArenasModule arenas;
    private final Supplier<Boolean> runs;
    private final Consumer<Player> play;
    private final Consumer<Player> kits;
    private final Consumer<Player> away;
    private final Supplier<List<Door>> doors;

    /**
     * @param runs whether the arenas module runs
     * @param play opens the list of all games
     * @param kits opens the kit editor
     * @param away takes a player to the server's lobby
     */
    public DuelsLobby(Plugin plugin, Database db, SceneBuilder builder, ArenasModule arenas, Supplier<World> world, Supplier<Boolean> runs, Predicate<Player> ready, Consumer<Player> play,
                      Consumer<Player> kits, Consumer<Player> away, Supplier<List<Door>> doors) {
        super(world, ready, new Stage(plugin, db, builder, "duels", Lobbies.VERSION, Lobbies::duels, 0, DuelGround.Y, Z));
        this.arenas = arenas;
        this.runs = runs;
        this.play = play;
        this.kits = kits;
        this.away = away;
        this.doors = doors;
    }

    @Override
    protected void opened(World w) {
        Duels.world(); // the rules of the matches
    }

    @Override
    protected void second(World w) {
        if (runs.get()) arenas.lobby(w);
    }

    private static String text(String name, int playing, int waiting) {
        return text(name, playing > 0 || waiting > 0 ? (playing > 0 ? "§a" + Msg.tr(null, playing + " playing") : "") + (playing > 0 && waiting > 0 ? "§7, " : "")
                + (waiting > 0 ? "§e" + Msg.tr(null, waiting + " waiting") : "") : "");
    }

    private static String text(String name, String state) {
        return "§f§l" + Msg.tr(null, name) + (state.isEmpty() ? "" : "\n" + state);
    }

    /** The mob of a game and how big it is. */
    private static Figure figure(GameKind g, int playing, int waiting, Consumer<Player> click) {
        return switch (g) {
            case FFA -> new Figure("wither_skeleton", 1, text(g.label, playing, waiting), click);
            case SUMO -> new Figure("slime", 1, text(g.label, playing, waiting), click);
            case SPLEEF -> new Figure("snow_golem", 1.2, text(g.label, playing, waiting), click);
            case TNTRUN -> new Figure("creeper", 1.1, text(g.label, playing, waiting), click);
            case TEAMFIGHT -> new Figure("pillager", 0.9, text(g.label, playing, waiting), click);
            case TDM -> new Figure("iron_golem", 1, text(g.label, playing, waiting), click);
            case CTF -> new Figure("fox", 1.7, text(g.label, playing, waiting), click);
            case PARKOUR -> new Figure("goat", 1, text("Parkour race", playing, waiting), click);
            case HIDESEEK -> new Figure("cat", 1.6, text(g.label, playing, waiting), click);
            case DUEL -> new Figure("vindicator", 1.2, text(g.label, playing, waiting), click);
        };
    }

    @Override
    protected List<Figure> figures() {
        List<Figure> out = new ArrayList<>();
        if (!runs.get()) return out;
        Duels duels = arenas.duels();
        // The front row is filled from its middle, so the best known games stand right ahead.
        if (duels.kits()) {
            out.add(new Figure("piglin_brute", 1.4, text("1v1 kits", arenas.dueling(null), duels.waiting(w -> w.startsWith("kit "))), p -> duels.open(p, null, null)));
            out.add(new Figure("evoker", 1, text("Crystal 1v1", arenas.dueling(DuelKit.CRYSTAL), duels.waiting(w -> w.equals("kit " + DuelKit.CRYSTAL.id()))), p -> pick(p, DuelKit.CRYSTAL.id())));
        }
        if (duels.bridges()) out.add(new Figure("villager", 0.8, text("Bridge", duels.playing(false), duels.waiting(Duels.BRIDGE::equals)), p -> pick(p, Duels.BRIDGE)));
        if (duels.fireballs()) out.add(new Figure("blaze", 1.1, text("Fireball", duels.playing(true), duels.waiting("fire"::equals)), p -> pick(p, FireKit.FIREBALL.id())));
        for (GameKind g : List.of(GameKind.TNTRUN, GameKind.TDM, GameKind.SPLEEF, GameKind.SUMO, GameKind.FFA, GameKind.CTF, GameKind.TEAMFIGHT, GameKind.HIDESEEK, GameKind.PARKOUR)) {
            if (arenas.openFor(g).stream().allMatch(arenas::reserved)) continue;
            out.add(figure(g, arenas.playing(g), arenas.waiting(g), p -> join(p, g)));
        }
        if (duels.practises()) out.add(new Figure("rabbit", 1.8, text("Bridge practice", ""), p -> p.performCommand("duels practice")));
        for (Door d : doors.get()) out.add(new Figure(d.look(), d.size(), text(d.name(), d.state().get()), d.go()));
        return spread(out);
    }

    /** Puts the first ones in the middle of the front row, and the next to their left and right. */
    private static List<Figure> spread(List<Figure> all) {
        List<Figure> out = new ArrayList<>(java.util.Collections.nCopies(17, null));
        int[] order = {4, 3, 5, 2, 6, 1, 7, 0, 8, 12, 13, 11, 14, 10, 15, 9, 16};
        for (int i = 0; i < Math.min(order.length, all.size()); i++) out.set(order[i], all.get(i));
        return out;
    }

    private void pick(Player p, String id) {
        arenas.duels().command(p, new String[] {"pick", id});
    }

    /** A second click takes them out of the line again. */
    private void join(Player p, GameKind g) {
        if (arenas.waitsFor(p, g)) p.performCommand("arena leave");
        else p.performCommand("arena join " + g.id());
    }

    @Override
    protected List<Tool> tools(Player p) {
        List<Tool> out = new ArrayList<>();
        out.add(new Tool(0, Material.IRON_SWORD, "Play", "Every game", play));
        if (runs.get()) out.add(new Tool(1, Material.CLOCK, "Wait for several", "Choose every game you like. The first one that is ready starts", v -> v.performCommand("q")));
        out.add(new Tool(4, Material.CHEST, "Your kits", "Sort the hotbar of every kit and make your own", kits));
        if (runs.get() && arenas.waitsFor(p) != null) {
            out.add(new Tool(7, Material.BARRIER, "Stop waiting", "Leave the line", v -> {
                arenas.stopWaiting(v);
                Msg.ok(v, "You don't wait any more.");
            }));
        }
        out.add(new Tool(8, Material.RED_BED, "To the lobby", "Leave the duels", away));
        return out;
    }

    @Override
    protected void look(Player p) {
        if (!runs.get()) return;
        String waits = p.getTicksLived() % 40 == 0 ? arenas.waitsFor(p) : null;
        if (waits != null) p.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize("§e" + Msg.tr(p, "You wait for: " + waits)));
    }

    // ---- the maps of the matches stand in the same world, and the matches look after them

    private boolean mine(Location at) {
        return Math.abs(at.getBlockZ() - Z) < 100;
    }

    @Override
    protected Object region(World w, int x, int z) {
        return Math.abs(z - Z) < 100 ? "lobby" : null;
    }

    @Override
    protected boolean mayBuild(Player p, Location at) {
        return staff(p) || !mine(at) && !here(p);
    }

    @Override
    protected boolean explosionsBreak(Location at) {
        return !mine(at);
    }
}
