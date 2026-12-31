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
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@code /duels}: duels with a chosen kit and way of fighting, and bridging. It belongs to the arenas module. What it
 * builds stands in a world of its own, {@value #WORLD}, and is built anew for every match. Main thread only.
 */
final class Duels {

    static final String WORLD = "cubora_duels";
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

        /** Without the way of fighting. */
        String game() {
            return kit != null ? kit.label : fire != null ? "Fireball" : "Bridge";
        }

        String label() {
            String what = kit != null ? kit.label : fire != null ? "Fireball, " + fire.label : "Bridge";
            return asks() ? what + (old ? ", 1.8 combat" : ", modern combat") : what;
        }
    }

    /** Takes a player to the lobby of the duels; false when there is none or they are there. */
    private java.util.function.Predicate<Player> lobby = p -> false;

    /** @param way takes a player to the lobby of the duels; false when there is none or they are there already */
    void lobby(java.util.function.Predicate<Player> way) {
        lobby = way;
    }

    /** The last duel of a player, to play it once more. */
    private record Last(UUID other, Choice choice, long at) { }

    private final Plugin plugin;
    private final ArenasModule arenas;
    private final SettingsService settings;
    private final Map<Choice, UUID> queue = new HashMap<>();
    private final AskLimits<UUID> asks = new AskLimits<>(60_000, 60_000);
    private final Map<UUID, Map<UUID, Choice>> asked = new HashMap<>();
    /** Their map is being built, and they are in no match yet. */
    private final Set<UUID> starting = new java.util.HashSet<>();
    private final Grounds grounds;
    /** For the arenas of single matches; the ones that stay have numbers of their own. */
    private long nextId = -1_000_000;
    private final Map<UUID, Bridge> bridges = new HashMap<>();
    /** Way of fighting each player chose last. */
    private final Map<UUID, Boolean> styles = new HashMap<>();
    private final Map<UUID, Long> called = new HashMap<>();
    /** What each player switched on in {@code /q}. */
    private final Map<UUID, Set<String>> picks = new HashMap<>();
    private final Map<UUID, Last> last = new HashMap<>();

    Duels(Plugin plugin, ArenasModule arenas, SettingsService settings, Grounds grounds) {
        this.grounds = grounds;
        this.plugin = plugin;
        this.arenas = arenas;
        this.settings = settings;
    }

    /** Their map is being built right now. */
    boolean starting(UUID player) {
        return starting.contains(player);
    }

    Bridge bridgeOf(UUID player) {
        return bridges.get(player);
    }

    void stop() {
        for (Bridge b : Set.copyOf(bridges.values())) b.end("Duels were switched off.");
        queue.clear();
        asks.clear();
        asked.clear();
        starting.clear();
        last.clear();
        called.clear();
    }

    void tick() {
        for (Bridge b : Set.copyOf(bridges.values())) b.tick();
    }

    void gone(Player p) {
        drop(p.getUniqueId());
        asked.remove(p.getUniqueId());
        styles.remove(p.getUniqueId());
        last.remove(p.getUniqueId());
        picks.remove(p.getUniqueId());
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

    boolean bridges() {
        return bridgeDuel();
    }

    boolean fireballs() {
        return fireball();
    }

    int playing() {
        return playing(true) + playing(false);
    }

    /** How many are in a duel over a gap, with fireballs or without. */
    int playing(boolean fire) {
        return (int) bridges.values().stream().filter(b -> !b.practice() && b.blasting() == fire).count();
    }

    int waiting() {
        return new java.util.HashSet<>(queue.values()).size();
    }

    int waiting(java.util.function.Predicate<String> what) {
        return (int) queue.entrySet().stream().filter(e -> what.test(e.getKey().kit() != null ? "kit " + e.getKey().id() : e.getKey().fire() != null ? "fire" : BRIDGE)).map(Map.Entry::getValue).distinct().count();
    }

    void stopWaiting(UUID player) {
        drop(player);
    }

    /** Out of every line; a player can wait for several. */
    private void drop(UUID player) {
        queue.values().removeIf(player::equals);
    }

    /** What the player waits for. */
    List<String> waitsFor(UUID player) {
        List<Choice> all = queue.entrySet().stream().filter(e -> e.getValue().equals(player)).map(Map.Entry::getKey).toList();
        return all.size() == 1 ? List.of(all.get(0).label()) : all.stream().map(Choice::game).distinct().toList();
    }

    /** @param target whom to challenge, or null @param before the screen this was opened from, or null */
    void open(Player p, String target, java.util.function.Consumer<Player> before) {
        if (arenas.playing(p) || bridges.containsKey(p.getUniqueId())) {
            Msg.info(p, "You are in a match. /duels leave takes you out.");
            return;
        }
        Map<String, Integer> waits = new HashMap<>();
        Set<String> counted = new java.util.HashSet<>(); // somebody may wait for the same kit with both ways of fighting
        queue.forEach((choice, u) -> {
            String id = choice.fire() == null ? choice.id() : FireKit.FIREBALL.id();
            if (!u.equals(p.getUniqueId()) && counted.add(id + u)) waits.merge(id, 1, Integer::sum);
        });
        DuelScreen main = DuelScreen.main(duel(), bridgeDuel(), practice(), fireball(), waits, arenas.waitsFor(p), target);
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
            case "" -> {
                if (!lobby.test(p)) open(p, null, null);
            }
            case "menu" -> open(p, args.length > 1 ? args[1] : null, null);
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
        if (kit == DuelKit.OWN && arenas.loadouts().own(p.getUniqueId()) == null) {
            Msg.info(p, "Make your kit first, then choose this again.");
            p.performCommand("kiteditor");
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
        arenas.stopWaiting(p);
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
        if (!mayCall(p)) return;
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o != p && arenas.refusal(o) == null) Clickable.button(o, p.getName() + " looks for an opponent: " + choice.label(), "[Fight]", "/duels queue " + choice.id() + (choice.old() ? " old" : " modern"));
        }
    }

    // ---- /q: waiting for several games at once

    /** What can be waited for: the kits, bridge and fireball, and the games of the arenas. */
    private List<Wait> waits() {
        List<Wait> out = new ArrayList<>();
        if (duel()) for (DuelKit k : DuelKit.values()) if (k != DuelKit.OWN) out.add(new Wait(k.id(), k.label, k.style == DuelKit.Style.ASK
                ? List.of(new Choice(k, null, false), new Choice(k, null, true)) : List.of(new Choice(k, null, k.style == DuelKit.Style.OLD)), null));
        if (bridgeDuel()) out.add(new Wait(BRIDGE, "Bridge", List.of(new Choice(null, null, true)), null));
        if (fireball()) out.add(new Wait("fireball", "Fireball", java.util.Arrays.stream(FireKit.values()).map(k -> new Choice(null, k, true)).toList(), null));
        for (GameKind g : arenas.lines()) out.add(new Wait(g.id(), g.label, List.of(), g));
        return out;
    }

    /** One line of {@code /q}: every way to play it, or a game of the arenas. */
    private record Wait(String id, String label, List<Choice> choices, GameKind game) { }

    List<String> queueWords() {
        List<String> out = new ArrayList<>(List.of("all", "leave"));
        for (Wait w : waits()) out.add(w.id());
        return out;
    }

    /** {@code /q}, {@code /q all}, {@code /q leave} or {@code /q <game> <game> ...}. */
    void several(Player p, String[] args) {
        if (!p.hasPermission(ArenasModule.PLAY)) {
            Msg.err(p, "You don't have permission to play in arenas.");
        } else if (args.length == 0) {
            if (!refused(p)) choose(p);
        } else if (args[0].equalsIgnoreCase("leave")) {
            leave(p);
        } else {
            Set<String> wanted = new java.util.HashSet<>();
            for (String word : args) wanted.add(word.toLowerCase(Locale.ROOT));
            List<Wait> found = waits().stream().filter(w -> wanted.contains("all") || wanted.contains(w.id())).toList();
            if (found.isEmpty()) Msg.err(p, "There is no such game. /q shows them all.");
            else line(p, found);
        }
    }

    private void choose(Player p) {
        List<Wait> all = waits();
        if (all.isEmpty()) {
            Msg.info(p, "Every kind of duel is switched off.");
            return;
        }
        Set<String> mine = picks.computeIfAbsent(p.getUniqueId(), u -> new java.util.HashSet<>());
        long chosen = all.stream().filter(w -> mine.contains(w.id())).count();
        com.mcserver.discordbot.game.gui.Dialogs.Screen screen = com.mcserver.discordbot.game.gui.Dialogs.screen("What do you want to play?")
                .text("Switch on all you like. The first one that is ready starts.").columns(3);
        if (chosen > 0) screen.button("Start waiting (" + chosen + ")", org.bukkit.Material.CLOCK, v -> line(v, waits().stream().filter(w -> mine.contains(w.id())).toList()));
        screen.button("Everything", org.bukkit.Material.NETHER_STAR, v -> line(v, waits()));
        if (arenas.waits(p)) screen.button("Stop waiting", org.bukkit.Material.BARRIER, this::leave);
        for (Wait w : all) {
            screen.toggle(w.label(), mine.contains(w.id()), v -> {
                if (!mine.remove(w.id())) mine.add(w.id());
                choose(v);
            });
        }
        screen.open(p);
    }

    /** Fights somebody who waits already, or stands in all of these lines. */
    private void line(Player p, List<Wait> wanted) {
        if (refused(p) || wanted.isEmpty()) return;
        arenas.stopWaiting(p);
        List<Choice> choices = new ArrayList<>();
        for (Wait w : wanted) choices.addAll(w.choices());
        java.util.Collections.shuffle(choices);
        for (Choice c : choices) {
            Player other = queue.get(c) == null ? null : Bukkit.getPlayer(queue.get(c));
            if (other == null || arenas.refusal(other) != null) continue;
            begin(other, p, c);
            return;
        }
        for (Choice c : choices) queue.put(c, p.getUniqueId());
        for (Wait w : wanted) if (w.game() != null) arenas.also(p, w.game());
        String what = wanted.size() > 3 ? wanted.size() + " games" : String.join(", ", wanted.stream().map(Wait::label).toList());
        Clickable.button(p, "You wait for: " + what, "[Cancel]", "/q leave");
        if (!mayCall(p)) return;
        String words = wanted.size() == waits().size() ? "all" : String.join(" ", wanted.stream().map(Wait::id).toList());
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o != p && arenas.refusal(o) == null) Clickable.button(o, p.getName() + " wants to play: " + what, "[Play]", "/q " + words);
        }
    }

    /** Not everyone hears of the same player again and again. */
    private boolean mayCall(Player p) {
        long now = System.currentTimeMillis();
        if (!settings.getBoolean("arenas.announce") || now - called.getOrDefault(p.getUniqueId(), 0L) < CALL_MILLIS) return false;
        called.values().removeIf(at -> now - at >= CALL_MILLIS);
        called.put(p.getUniqueId(), now);
        return true;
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
        } else if (arenas.waits(p)) {
            arenas.stopWaiting(p);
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
        arenas.stopWaiting(a);
        arenas.stopWaiting(b);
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
        String own = kit != DuelKit.OWN ? null : arenas.loadouts().own(a.getUniqueId()) != null ? arenas.loadouts().own(a.getUniqueId()) : arenas.loadouts().own(b.getUniqueId());
        if (own != null) Msg.info(b, "You fight with the kit " + a.getName() + " made.");
        java.util.function.Consumer<Player> outfit = p -> {
            if (own != null) {
                com.mcserver.discordbot.game.loadout.Loadouts.give(p, own);
                return;
            }
            kit.give(p, choice.old());
            arenas.loadouts().arrange(p, kit.layout(choice.old()));
        };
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
        com.mcserver.discordbot.game.scene.Maps map = DuelGround.kind(kit.ground);
        building(map, List.of(a, b));
        starting.addAll(ids);
        grounds.take(world, map, ground -> {
            starting.removeAll(ids);
            if (gone(a, b)) {
                grounds.release(world, ground);
                over.accept(new Match.Result(null, false, null, Map.of(), Map.of(), 0, null));
                return;
            }
            Arena arena = new Arena(nextId--, kit.label, kit.ground == DuelKit.Ground.RING ? GameKind.SUMO : GameKind.DUEL);
            arena.max = 2;
            arena.seconds = kit.seconds;
            ground.setUp(arena, WORLD);
            if (kit.builds()) grounds.spoil(ground);
            arenas.fight(arena, List.of(a, b), kit, kit.builds() ? ground : null, outfit, result -> {
                grounds.release(world, ground);
                over.accept(result);
            });
        });
    }

    /** Says that it takes a moment when the map has to be built first. */
    private void building(com.mcserver.discordbot.game.scene.Maps map, List<Player> players) {
        if (grounds.waits(map)) for (Player p : players) Msg.info(p, "Your arena is being built. It takes a few seconds.");
    }

    /** One of them can't play any more, after the map was built. */
    private boolean gone(Player... players) {
        boolean out = false;
        for (Player p : players) {
            String no = !p.isOnline() ? "They left the server." : arenas.refusal(p);
            if (no == null) continue;
            out = true;
            for (Player o : players) if (o.isOnline()) Msg.err(o, p.getName() + " can't play right now, so the match is off.");
        }
        return out;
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
        FireKit fire = choice == null ? null : choice.fire();
        List<UUID> ids = players.stream().map(Player::getUniqueId).toList();
        building(com.mcserver.discordbot.game.scene.Maps.BRIDGE, players);
        starting.addAll(ids);
        grounds.take(world, com.mcserver.discordbot.game.scene.Maps.BRIDGE, ground -> {
            starting.removeAll(ids);
            if (gone(players.toArray(Player[]::new))) {
                ids.forEach(u -> CombatStyle.force(u, null));
                grounds.release(world, ground);
                return;
            }
            Bridge b = new Bridge(plugin, arenas, arenas.keeper(), world, ground, choice == null, (int) settings.getInt(fire == null ? "arenas.bridge-goals" : "arenas.fireball-points"), fire, players, done -> {
                bridges.values().removeIf(v -> v == done);
                done.players().forEach(u -> CombatStyle.force(u, null));
                grounds.release(world, ground);
                if (choice != null && done.decided()) offerAgain(done.players(), choice);
            });
            for (Player p : players) bridges.put(p.getUniqueId(), b);
            b.begin(players);
        });
    }

    /** The world of the duels, made the first time it is needed. */
    static World world() {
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
