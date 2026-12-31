package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.guild.Interactions;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Whoever linked their account on one server of this computer does not have to do it again on another one with the same
 * bot. The launcher names a folder that all its servers share ({@value #VARIABLE}); each server keeps a list of its own
 * links there and only reads the lists of the others. A link that is gone on a server is gone from its list too.
 *
 * <p>Where Minecraft checks accounts the link is taken over at once. Elsewhere anybody can join under any name, so the
 * Discord account is asked first, with a button in a private message.
 */
public final class SharedLinks implements Interactions.Handler {

    static final String VARIABLE = "CUBORA_SHARED";
    public static final String KEY = "relink";
    private static final long ASK_MILLIS = 10 * 60_000;
    /** The same Discord account is not asked again and again, whoever joins under that name. */
    private static final long QUIET_MILLIS = 60 * 60_000;

    record Known(UUID uuid, String name, String discordId) {
        String line() {
            return uuid + "\t" + name + "\t" + discordId;
        }

        /** Null for a line that is none. */
        static Known read(String line) {
            String[] parts = line.split("\t");
            if (parts.length != 3 || !parts[2].matches("\\d{15,22}")) return null;
            try {
                return new Known(UUID.fromString(parts[0]), parts[1], parts[2]);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    private record Asked(UUID uuid, String name, String discordId, long at) { }

    private final JavaPlugin plugin;
    private final Database db;
    private final LinkStore links;
    private final LinkEffects effects;
    private final Supplier<JDA> jda;
    /** Null where no launcher runs the server. */
    private final Path folder;
    private final Map<String, Asked> asked = new ConcurrentHashMap<>();
    private final Map<String, Long> quiet = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private volatile String written = "";

    public SharedLinks(JavaPlugin plugin, Database db, LinkStore links, LinkEffects effects, Supplier<JDA> jda) {
        this.plugin = plugin;
        this.db = db;
        this.links = links;
        this.effects = effects;
        this.jda = jda;
        String shared = System.getenv(VARIABLE);
        this.folder = shared == null || shared.isBlank() ? null : Path.of(shared, "links");
    }

    public void start() {
        if (folder != null) Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::write, 20 * 20, 60 * 20);
    }

    /** One folder for each bot. Null until it is connected. */
    private Path ofBot() {
        JDA bot = jda.get();
        return folder == null || bot == null || bot.getStatus() != JDA.Status.CONNECTED ? null : folder.resolve(bot.getSelfUser().getId());
    }

    private static Path home() {
        return Path.of("").toAbsolutePath().normalize();
    }

    private static String fileOf(Path server) {
        return UUID.nameUUIDFromBytes(server.toString().getBytes(StandardCharsets.UTF_8)) + ".txt";
    }

    /** Keeps this server's list as its links are now. */
    private void write() {
        Path dir = ofBot();
        if (dir == null) return;
        try {
            List<String> lines = new ArrayList<>(List.of(home().toString()));
            lines.addAll(db.query("SELECT l.uuid, p.name, l.discord_id FROM links l JOIN players p ON p.uuid = l.uuid ORDER BY l.uuid",
                    r -> new Known(UUID.fromString(r.getString(1)), r.getString(2), r.getString(3)).line()));
            String text = String.join("\n", lines);
            if (text.equals(written)) return;
            Files.createDirectories(dir);
            Path file = dir.resolve(fileOf(home()));
            Path fresh = dir.resolve(file.getFileName() + ".new");
            Files.writeString(fresh, text);
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            written = text;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("The links could not be kept for your other servers: " + e.getMessage());
        }
    }

    /** What the other servers know about this player: by account, or else by name. The list of a deleted server goes too. */
    static Known find(Path dir, String own, UUID uuid, String name) throws IOException {
        Known byName = null;
        if (!Files.isDirectory(dir)) return null;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.txt")) {
            for (Path file : files) {
                if (file.getFileName().toString().equals(own)) continue;
                List<String> lines = Files.readAllLines(file);
                if (lines.isEmpty() || !Files.isDirectory(Path.of(lines.get(0)))) {
                    Files.deleteIfExists(file);
                    continue;
                }
                for (String line : lines.subList(1, lines.size())) {
                    Known one = Known.read(line);
                    if (one == null) continue;
                    if (one.uuid().equals(uuid)) return one;
                    if (one.name().equalsIgnoreCase(name)) byName = one;
                }
            }
        }
        return byName;
    }

    /**
     * For a player without a link: takes theirs over from another server, or asks on Discord.
     *
     * @return what to tell the player, or null when no other server knows them. Not on the main thread.
     */
    String offer(UUID uuid, String name) {
        Path dir = ofBot();
        if (dir == null || !links.policy().open()) return null;
        try {
            Known known = find(dir, fileOf(home()), uuid, name);
            if (known == null || links.getUuidByDiscordId(known.discordId()) != null) return null;
            // Whoever took the link away here does not want it back.
            List<LinkStore.HistoryRow> before = links.history(uuid, 1);
            if (!before.isEmpty() && before.get(0).action().endsWith("UNLINK")) return null;
            if (Bukkit.getOnlineMode() && known.uuid().equals(uuid)) {
                if (!links.takeOver(uuid, known.discordId())) return null;
                effects.applyLink(known.discordId(), name);
                return "Your Discord is linked here too, as on the other server.";
            }
            return ask(new Asked(uuid, name, known.discordId(), System.currentTimeMillis())) ? "Look at your Discord messages: one click links your account here too." : null;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("The links of your other servers could not be read: " + e.getMessage());
            return null;
        }
    }

    private boolean ask(Asked one) {
        long now = System.currentTimeMillis();
        asked.values().removeIf(a -> now - a.at() > ASK_MILLIS);
        quiet.values().removeIf(at -> now - at > QUIET_MILLIS);
        JDA bot = jda.get();
        if (bot == null || quiet.putIfAbsent(one.discordId(), now) != null) return false;
        String token = Long.toHexString(random.nextLong() & Long.MAX_VALUE);
        asked.put(token, one);
        String text = "**" + one.name() + "** has just joined another Minecraft server of yours that uses this bot. Is that you? Then I link your account there too.\nIf you are not playing right now, press No.";
        bot.retrieveUserById(one.discordId()).queue(user -> user.openPrivateChannel().queue(
                dm -> dm.sendMessage(text).setComponents(ActionRow.of(Button.success(Interactions.id(KEY, "yes", token), "Yes, link it"), Button.secondary(Interactions.id(KEY, "no", token), "No")))
                        .queue(ok -> { }, error -> { }), error -> { }), error -> { });
        return true;
    }

    @Override
    public void button(ButtonInteractionEvent event, String[] args) {
        Asked one = args.length < 2 ? null : asked.get(args[1]);
        if (one == null || !one.discordId().equals(event.getUser().getId()) || !asked.remove(args[1], one) || System.currentTimeMillis() - one.at() > ASK_MILLIS) {
            event.editMessage("This question is too old. Type `/link` in Minecraft to link your account.").setComponents().queue(ok -> { }, error -> { });
            return;
        }
        if (!args[0].equals("yes")) {
            event.editMessage("Okay, nothing was linked.").setComponents().queue(ok -> { }, error -> { });
            return;
        }
        event.deferEdit().queue(ok -> { }, error -> { });
        boolean done = links.takeOver(one.uuid(), one.discordId());
        event.getHook().editOriginal(done ? "✅ Linked to **" + one.name() + "**." : "That did not work. Type `/link` in Minecraft to link your account.").setComponents().queue(ok -> { }, error -> { });
        if (!done) return;
        effects.applyLink(one.discordId(), one.name());
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = Bukkit.getPlayer(one.uuid());
            if (p != null) Msg.ok(p, "Linked! Your Discord account is connected here too.");
        });
    }
}
