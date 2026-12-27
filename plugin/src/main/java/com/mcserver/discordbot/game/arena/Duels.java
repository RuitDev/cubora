package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.game.combat.CombatStyle;
import com.mcserver.discordbot.game.group.AskLimits;
import com.mcserver.discordbot.game.group.Clickable;
import com.mcserver.discordbot.game.mode.ModeWorlds;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * {@code /duels}: duels with a chosen kit and way of fighting, and bridging. It belongs to the arenas module. What it
 * builds stands in a world of its own, {@value #WORLD}, and is built anew for every match. Main thread only.
 */
final class Duels {

    static final String WORLD = "cubora_duels";
    /** Far enough apart that nobody sees or reaches another match. */
    private static final int APART = 300;

    static final String BRIDGE = "bridge";
    /** Between two calls to everyone by the same player. */
    private static final long CALL_MILLIS = 60_000;
    private static final long AGAIN_MILLIS = 60_000;

    /** What two players must agree on. A bridge duel has neither kit, a fireball duel only {@code fire}. */
    private record Choice(DuelKit kit, FireKit fire, boolean old) {
        String id() {
            return kit != null ? kit.id() : fire != null ? fire.id() : BRIDGE;
        }

        boolean asks() {
            return kit != null && kit.style == DuelKit.Style.ASK;
        }

        String label() {
            String what = kit != null ? kit.label : fire != null ? "Fireball, " + fire.label : "Bridge";
            return asks() ? what + (old ? ", 1.8 combat" : ", modern combat") : what;
        }
    }

    /** The last duel of a player, to play it once more. */
    private record Last(UUID other, Choice choice, long at) { }

    private final Plugin plugin;
    private final ArenasModule arenas;
    private final SettingsService settings;
    private final Map<Choice, UUID> queue = new HashMap<>();
    private final AskLimits<UUID> asks = new AskLimits<>(60_000, 60_000);
    private final Map<UUID, Map<UUID, Choice>> asked = new HashMap<>();
    private final Set<Integer> taken = new LinkedHashSet<>();
    private final Map<UUID, Bridge> bridges = new HashMap<>();
    /** Way of fighting each player chose last. */
    private final Map<UUID, Boolean> styles = new HashMap<>();
    private final Map<UUID, Long> called = new HashMap<>();
    private final Map<UUID, Last> last = new HashMap<>();

    Duels(Plugin plugin, ArenasModule arenas, SettingsService settings) {
        this.plugin = plugin;
        this.arenas = arenas;
        this.settings = settings;
    }

    Bridge bridgeOf(UUID player) {
        return bridges.get(player);
    }

    void stop() {
        for (Bridge b : Set.copyOf(bridges.values())) b.end("Duels were switched off.");
        queue.clear();
        asks.clear();
        asked.clear();
        taken.clear();
        last.clear();
        called.clear();
    }

    void tick() {
        for (Bridge b : Set.copyOf(bridges.values())) b.tick();
    }

    void gone(Player p) {
        queue.values().remove(p.getUniqueId());
        asked.remove(p.getUniqueId());
        styles.remove(p.getUniqueId());
        last.remove(p.getUniqueId());
        Bridge b = bridges.get(p.getUniqueId());
        if (b != null) b.quit(p);
    }

    private boolean duel() {
        return settings.getBoolean("arenas.duel-menu") && settings.getBoolean(GameKind.DUEL.settingKey());
    }

    private boolean bridgeDuel() {
        return settings.getBoolean("arenas.bridge-duel");
    }

    private boolean practice() {
        return settings.getBoolean("arenas.bridge-practice");
    }

    private boolean fireball() {
        return settings.getBoolean("arenas.fireball-duel");
    }

    /** True when {@code /duels} has something to offer. */
    boolean any() {
        return duel() || bridgeDuel() || practice() || fireball();
    }

    boolean kits() {
        return duel();
    }

    boolean practises() {
        return practice();
    }

    int playing() {
        return (int) bridges.values().stream().filter(b -> !b.practice()).count();
    }

    int waiting() {
        return queue.size();
    }

    void stopWaiting(UUID player) {
        queue.values().remove(player);
    }

    /** What the player waits for, or null. */
    String waitsFor(UUID player) {
        for (Map.Entry<Choice, UUID> e : queue.entrySet()) if (e.getValue().equals(player)) return e.getKey().label();
        return null;
    }

    /** @param target whom to challenge, or null @param before the screen this was opened from, or null */
    void open(Player p, String target, java.util.function.Consumer<Player> before) {
        if (arenas.playing(p) || bridges.containsKey(p.getUniqueId())) {
            Msg.info(p, "You are in a match. /duels leave takes you out.");
            return;
        }
        Map<String, Integer> waits = new HashMap<>();
        queue.forEach((choice, u) -> {
            if (!u.equals(p.getUniqueId())) waits.merge(choice.fire() == null ? choice.id() : FireKit.FIREBALL.id(), 1, Integer::sum);
        });
        DuelScreen main = DuelScreen.main(duel(), bridgeDuel(), practice(), fireball(), waits, waitsFor(p.getUniqueId()), target);
        if (main.options().isEmpty()) Msg.info(p, "Every kind of duel is switched off.");
        else DuelDraw.open(p, main, before, this::command);
    }

    void command(Player p, String[] args) {
        if (!p.hasPermission(ArenasModule.PLAY)) {
            Msg.err(p, "You don't have permission to play in arenas.");
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "", "menu" -> open(p, args.length > 1 ? args[1] : null, null);
            case "leave" -> leave(p);
            case "practice" -> practise(p);
            case "again" -> again(p);
            case "pick", "queue", "challenge" -> choose(p, sub, args);
            case "accept", "deny" -> answer(p, sub.equals("accept"), args.length > 1 ? args[1] : "");
            default -> Msg.info(p, "/duels | practice | leave | accept <player> | deny <player>");
        }
    }

    List<String> complete(String[] args) {
        return args.length == 1 ? Lookup.matching(List.of("practice", "leave", "accept", "deny"), args) : List.of();
    }

    /** {@code <pick|queue|challenge> <kit, bridge or fireball kit> [old|modern] [player]}. */
    private void choose(Player p, String sub, String[] args) {
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        DuelKit kit = DuelKit.find(id);
        FireKit fire = null;
        for (FireKit k : FireKit.values()) if (k.id().equals(id)) fire = k;
        if (kit == null && fire == null && !id.equals(BRIDGE)) return;
        if (!(kit != null ? duel() : fire != null ? fireball() : bridgeDuel())) {
            Msg.err(p, "That is switched off.");
            return;
        }
        int next = 2;
        Boolean said = null;
        if (args.length > next && (args[next].equalsIgnoreCase("old") || args[next].equalsIgnoreCase("modern"))) said = args[next++].equalsIgnoreCase("old");
        String name = args.length > next ? args[next] : null;
        boolean asks = kit != null && kit.style == DuelKit.Style.ASK;
        if (fire != null && said == null && name == null && !waits(p, new Choice(null, fire, true))) {
            for (FireKit k : FireKit.values()) if (waits(p, new Choice(null, k, true))) fire = k;
        }
        // Both bridge games are fought as in 1.8, where they come from.
        boolean old = kit == null || kit.style == DuelKit.Style.OLD;
        if (asks) {
            old = said != null ? said : styles.getOrDefault(p.getUniqueId(), false);
            if (said != null) styles.put(p.getUniqueId(), said);
            else if (name == null && !waits(p, new Choice(kit, null, old)) && waits(p, new Choice(kit, null, !old))) old = !old; // somebody waits for it the other way
        }
        Choice choice = new Choice(kit, fire, old);
        switch (sub) {
            case "pick" -> {
                List<String> others = new ArrayList<>();
                for (Player o : Bukkit.getOnlinePlayers()) if (o != p && p.canSee(o) && arenas.refusal(o) == null) others.add(o.getName());
                String label = kit != null ? kit.label : fire != null ? "Fireball" : "Bridge";
                DuelDraw.open(p, DuelScreen.opponents(choice.id(), label, old, asks, fire, waits(p, choice) ? 1 : 0, others, name), null, this::command);
            }
            case "queue" -> queue(p, choice);
            default -> challenge(p, choice, name == null ? "" : name);
        }
    }

    /** Whether somebody else waits for exactly this. */
    private boolean waits(Player p, Choice choice) {
        UUID u = queue.get(choice);
        return u != null && !u.equals(p.getUniqueId());
    }

    private boolean refused(Player p) {
        String no = arenas.refusal(p);
        if (no != null) Msg.err(p, no);
        return no != null;
    }

    private void queue(Player p, Choice choice) {
        if (refused(p)) return;
        queue.values().remove(p.getUniqueId());
        UUID waits = queue.get(choice);
        Player other = waits == null ? null : Bukkit.getPlayer(waits);
        String theirs = other == null ? null : arenas.refusal(other);
        if (other != null && theirs == null) {
            queue.remove(choice);
            begin(other, p, choice);
            return;
        }
        if (other != null) Msg.info(other, "You don't wait for a duel any more: " + theirs);
        queue.put(choice, p.getUniqueId());
        Clickable.button(p, "You wait for an opponent: " + choice.label(), "[Cancel]", "/duels leave");
        long now = System.currentTimeMillis();
        if (!settings.getBoolean("arenas.announce") || now - called.getOrDefault(p.getUniqueId(), 0L) < CALL_MILLIS) return;
        called.values().removeIf(at -> now - at >= CALL_MILLIS);
        called.put(p.getUniqueId(), now);
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o != p && arenas.refusal(o) == null) Clickable.button(o, p.getName() + " looks for an opponent: " + choice.label(), "[Fight]", "/duels queue " + choice.id() + (choice.old() ? " old" : " modern"));
        }
    }

    private void challenge(Player p, Choice choice, String name) {
        Player other = Bukkit.getPlayerExact(name);
        if (other == null || other == p || !p.canSee(other)) {
            Msg.err(p, "Choose an online player.");
            return;
        }
        if (refused(p)) return;
        if (arenas.refusal(other) != null) {
            Msg.err(p, other.getName() + " can't duel right now.");
            return;
        }
        String no = AskLimits.refusal(asks.offer(p.getUniqueId(), other.getUniqueId(), p.getUniqueId()), other.getName());
        if (no != null) {
            Msg.err(p, no);
            return;
        }
        asked.computeIfAbsent(other.getUniqueId(), k -> new HashMap<>()).put(p.getUniqueId(), choice);
        Msg.ok(p, "Asked " + other.getName() + ". They have a minute to answer.");
        Msg.info(other, p.getName() + " challenges you: " + choice.label() + ". You get your own items back.");
        Clickable.answer(other, "/duels accept " + p.getName(), "/duels deny " + p.getName());
    }

    private void answer(Player p, boolean yes, String name) {
        Player other = Bukkit.getPlayerExact(name);
        Choice choice = other == null ? null : asked.getOrDefault(p.getUniqueId(), Map.of()).get(other.getUniqueId());
        if (choice == null || !asks.isOpen(p.getUniqueId(), other.getUniqueId())) {
            Msg.err(p, "You have no open challenge from that player.");
        } else if (!yes) {
            asks.decline(p.getUniqueId(), other.getUniqueId());
            Msg.ok(p, "Declined.");
        } else if (!refused(p)) {
            if (arenas.refusal(other) != null) {
                Msg.err(p, other.getName() + " can't duel right now.");
                return;
            }
            asks.take(p.getUniqueId(), other.getUniqueId());
            asked.getOrDefault(p.getUniqueId(), Map.of()).remove(other.getUniqueId());
            begin(other, p, choice);
        }
    }

    private void leave(Player p) {
        Bridge b = bridges.get(p.getUniqueId());
        Match m = arenas.matchOf(p.getUniqueId());
        if (b != null) {
            b.end(p.getName() + " left.");
        } else if (m != null) {
            m.leave(p);
            Msg.ok(p, "You left the arena.");
        } else if (queue.values().remove(p.getUniqueId())) {
            Msg.ok(p, "You don't wait any more.");
        } else {
            Msg.err(p, "You are not in a duel.");
        }
    }

    private void practise(Player p) {
        if (!practice()) Msg.err(p, "That is switched off.");
        else if (!refused(p)) bridge(List.of(p), null);
    }

    /** Whether this player has an open challenge from the other one here, and not in {@code /duel}. */
    boolean asks(Player to, Player from) {
        return asks.isOpen(to.getUniqueId(), from.getUniqueId());
    }

    /** The last duel once more: a challenge, or the answer when the other one asked first. */
    private void again(Player p) {
        Last was = last.get(p.getUniqueId());
        Player other = was == null || System.currentTimeMillis() - was.at() > AGAIN_MILLIS ? null : Bukkit.getPlayer(was.other());
        if (other == null) Msg.err(p, "That is over. /duels starts a new one.");
        else if (asks(p, other)) answer(p, true, other.getName());
        else challenge(p, was.choice(), other.getName());
    }

    private void offerAgain(List<UUID> ids, Choice choice) {
        for (int i = 0; i < 2; i++) {
            Player p = Bukkit.getPlayer(ids.get(i));
            if (p == null || Bukkit.getPlayer(ids.get(1 - i)) == null) continue;
            last.put(p.getUniqueId(), new Last(ids.get(1 - i), choice, System.currentTimeMillis()));
            Clickable.button(p, "The same duel once more?", "[Again]", "/duels again");
        }
    }

    private void begin(Player a, Player b, Choice choice) {
        List<UUID> ids = List.of(a.getUniqueId(), b.getUniqueId());
        queue.values().removeAll(ids);
        ids.forEach(u -> CombatStyle.force(u, choice.old()));
        if (choice.kit() == null) {
            bridge(List.of(a, b), choice);
            return;
        }
        DuelKit kit = choice.kit();
        java.util.function.Consumer<Match.Result> over = result -> {
            ids.forEach(u -> CombatStyle.force(u, null));
            if (result.decided()) offerAgain(ids, choice);
        };
        java.util.function.Consumer<Player> outfit = p -> kit.give(p, choice.old());
        // An arena of the staff's own comes first where the kit fits in; the ready-made one is only a plain box.
        Arena free = kit.ground != DuelKit.Ground.FIELD || kit == DuelKit.POTION ? null
                : arenas.openFor(GameKind.DUEL).stream().filter(arenas::isFree).filter(x -> !arenas.reserved(x) && !x.name.startsWith("hub_")).findFirst().orElse(null);
        if (free != null) {
            arenas.fight(free, List.of(a, b), kit, null, outfit, over);
            return;
        }
        World world = world();
        if (world == null) {
            ids.forEach(u -> CombatStyle.force(u, null));
            Msg.err(a, "The world for duels could not be made (see the server log).");
            Msg.err(b, "The world for duels could not be made (see the server log).");
            return;
        }
        int slot = slot();
        Arena arena = new Arena(-1 - slot, kit.label, kit == DuelKit.SUMO ? GameKind.SUMO : GameKind.DUEL);
        arena.max = 2;
        arena.seconds = kit.seconds;
        DuelGround ground = null;
        Plan plan;
        if (kit == DuelKit.SUMO) {
            Blueprint ring = new Blueprint(GameKind.SUMO, slot * APART, 64, -APART);
            ring.setUp(arena, WORLD);
            plan = ring::at;
        } else {
            ground = new DuelGround(kit.ground, slot * APART, 64, -APART, ThreadLocalRandom.current().nextInt(DuelGround.LOOK_COUNT));
            ground.setUp(arena, WORLD);
            plan = ground::at;
        }
        // The kinds of ground have different sizes, so what stood here before goes first.
        put(world, new Region(slot * APART - 24, 64, -APART - 24, slot * APART + 24, 64 + 25, -APART + 24), arena.region(), plan);
        arenas.fight(arena, List.of(a, b), kit, kit.builds() ? ground : null, outfit, result -> {
            if (kit.builds()) put(world, arena.region(), arena.region(), plan);
            release(slot);
            over.accept(result);
        });
    }

    private interface Plan {
        String at(int x, int y, int z);
    }

    /** Makes a box look like the plan, with air outside of {@code inside}. Only what differs is changed. */
    private static void put(World world, Region box, Region inside, Plan plan) {
        for (int y = box.y1(); y <= box.y2(); y++) {
            for (int x = box.x1(); x <= box.x2(); x++) {
                for (int z = box.z1(); z <= box.z2(); z++) {
                    Material want = inside.hasBlock(x, y, z) ? Material.valueOf(plan.at(x, y, z)) : Material.AIR;
                    org.bukkit.block.Block b = world.getBlockAt(x, y, z);
                    if (b.getType() != want) b.setType(want, false);
                }
            }
        }
    }

    /** @param choice null for practice */
    private void bridge(List<Player> players, Choice choice) {
        World world = world();
        if (world == null) {
            for (Player p : players) {
                CombatStyle.force(p.getUniqueId(), null);
                Msg.err(p, "The world for duels could not be made (see the server log).");
            }
            return;
        }
        int slot = slot();
        FireKit fire = choice == null ? null : choice.fire();
        Bridge b = new Bridge(plugin, arenas.keeper(), world, slot * APART, choice == null, (int) settings.getInt(fire == null ? "arenas.bridge-goals" : "arenas.fireball-points"), fire, players, done -> {
            bridges.values().removeIf(v -> v == done);
            done.players().forEach(u -> CombatStyle.force(u, null));
            release(slot);
            if (choice != null && done.decided()) offerAgain(done.players(), choice);
        });
        for (Player p : players) bridges.put(p.getUniqueId(), b);
        b.begin(players);
    }

    private int slot() {
        int n = 0;
        while (taken.contains(n)) n++;
        taken.add(n);
        return n;
    }

    private void release(int slot) {
        taken.remove(slot);
    }

    /** The world of the duels, made the first time it is needed. */
    private static World world() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) w = ModeWorlds.empty(WORLD);
        if (w != null) {
            w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            w.setTime(6000);
            // Not what the server's own worlds have: explosions and fights go by the difficulty.
            w.setPVP(true);
            w.setDifficulty(org.bukkit.Difficulty.NORMAL);
        }
        return w;
    }
}
