package com.mcserver.discordbot.game.ops;

import com.destroystokyo.paper.event.player.PlayerHandshakeEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carries a request for access from somebody's launcher to the launcher that runs this server, over the address players
 * join with. The other launcher begins to join and puts its request behind the address, the way Forge marks its clients;
 * it is turned away with the answer before anybody joins. Asking changes nothing on the server: the owner decides in the
 * launcher, and what it answers is locked for the one who asked. Closed until the launcher opens it, so a server without
 * the launcher never listens. The other side of this is {@code launcher/src/main/core/access.js}; change both together.
 */
public final class AccessDoor implements Listener {

    /** What asks: the key of the one who asks, and their name. Both in letters that are safe in a console line. */
    private static final Pattern ASKED = Pattern.compile("\0cubora1\0([A-Za-z0-9_-]{43})\\.([A-Za-z0-9_-]{1,96})$");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern ANSWER = Pattern.compile("no|[A-Za-z0-9_-]{40,2000}");

    /** Who asked and what they were told. Pure, and used by several threads. */
    static final class Book {
        static final int MOST_WAITING = 10, MOST = 60;
        static final long PAUSE = 3_000, KEPT = 24 * 3_600_000L, FORGOTTEN = 10 * 60_000L;

        private record Entry(String answer, long at) { }

        private final Map<String, Entry> entries = new LinkedHashMap<>();
        private long last = Long.MIN_VALUE / 2;

        /** What to say, and whether the owner has to hear of it. */
        record Said(String text, boolean fresh) { }

        synchronized Said ask(String key, long now) {
            entries.values().removeIf(e -> now - e.at > (e.answer == null ? FORGOTTEN : KEPT));
            Entry known = entries.get(key);
            if (known != null) {
                if (known.answer == null) entries.put(key, new Entry(null, now)); // still there
                return new Said(known.answer == null ? "waiting" : known.answer.equals("no") ? "no" : "yes " + known.answer, false);
            }
            // Strangers can ask too: a flood of them neither fills the memory nor the owner's screen.
            if (now - last < PAUSE || entries.values().stream().filter(e -> e.answer == null).count() >= MOST_WAITING) return new Said("busy", false);
            last = now;
            entries.put(key, new Entry(null, now));
            return new Said("waiting", true);
        }

        synchronized void answer(String key, String answer, long now) {
            entries.remove(key);
            entries.put(key, new Entry(answer, now));
            Iterator<String> oldest = new ArrayList<>(entries.keySet()).iterator();
            while (entries.size() > MOST && oldest.hasNext()) entries.remove(oldest.next());
        }

        synchronized void clear() {
            entries.clear();
        }
    }

    private final Plugin plugin;
    private final Book book = new Book();
    private boolean open;

    public AccessDoor(Plugin plugin) {
        this.plugin = plugin;
    }

    /** {@code /cubora access open|close|answer <key> <answer>}, for the launcher. Nobody in the game can use it. */
    public void command(CommandSender sender, List<String> args) {
        if (!(sender instanceof ConsoleCommandSender)) return;
        switch (args.isEmpty() ? "" : args.get(0)) {
            case "open" -> {
                if (!open) Bukkit.getPluginManager().registerEvents(this, plugin);
                open = true;
            }
            case "close" -> {
                HandlerList.unregisterAll(this);
                open = false;
                book.clear();
            }
            case "answer" -> {
                if (args.size() == 3 && KEY.matcher(args.get(1)).matches() && ANSWER.matcher(args.get(2)).matches()) {
                    book.answer(args.get(1), args.get(2), System.currentTimeMillis());
                }
            }
            default -> { }
        }
    }

    /** Comes for everyone who joins; whoever does not ask for access goes on as if this was not here. */
    @EventHandler
    public void onHandshake(PlayerHandshakeEvent e) {
        Matcher asked = ASKED.matcher(e.getOriginalHandshake());
        if (!asked.find()) return;
        Book.Said said = book.ask(asked.group(1), System.currentTimeMillis());
        // The launcher reads this line. Never change it.
        if (said.fresh()) plugin.getLogger().info("Cubora access request: " + asked.group(1) + " " + asked.group(2));
        e.setCancelled(false);
        e.setFailed(true);
        e.failMessage(Component.text("CUBORA1 " + said.text()));
    }
}
