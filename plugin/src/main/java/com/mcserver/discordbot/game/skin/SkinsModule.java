package com.mcserver.discordbot.game.skin;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The {@code skins} module: with online mode off Minecraft tells nobody how a player looks, so everyone is Steve or
 * Alex. Here a player without a skin gets the one of the Minecraft account with the same name. Whoever has a skin
 * already, from a proxy or another plugin, keeps it. Only the look is taken: it proves nothing about who somebody is.
 */
public final class SkinsModule implements Listener, CommandExecutor {

    /** Plugins that look after skins themselves. */
    private static final List<String> OTHERS = List.of("SkinsRestorer", "SkinRestorer", "CustomSkinsManager", "SkinSystem");
    private static final long KEPT_MILLIS = TimeUnit.HOURS.toMillis(6);
    private static final int MOST_KEPT = 2000;
    /** Seconds a join waits for the skin. When it comes later the player gets it while they play. */
    private static final int PATIENCE = 2;

    private record Kept(CompletableFuture<SkinSource.Skin> skin, long at) { }

    private final Plugin plugin;
    private final SkinSource source;
    private final Map<String, Kept> known = new ConcurrentHashMap<>();
    private ExecutorService asking;
    /** What was found before, so a skin stays when Mojang does not answer or after a restart. Null without a folder. */
    private SkinMemory memory;

    public SkinsModule(Plugin plugin) {
        this(plugin, new SkinSource());
    }

    SkinsModule(Plugin plugin, SkinSource source) {
        this.plugin = plugin;
        this.source = source;
    }

    public void start() {
        if (plugin != null && plugin.getDataFolder() != null) memory = new SkinMemory(new File(plugin.getDataFolder(), "skins.yml"), plugin.getLogger());
        asking = Executors.newFixedThreadPool(2, work -> {
            Thread thread = new Thread(work, "Cubora-Skins");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void stop() {
        asking.shutdownNow();
        known.clear();
    }

    private static boolean others() {
        return OTHERS.stream().anyMatch(Bukkit.getPluginManager()::isPluginEnabled);
    }

    /** The skin of an account name, asked once and then remembered for some hours. An answer that failed is asked for again. */
    CompletableFuture<SkinSource.Skin> skin(String name) {
        long now = System.currentTimeMillis();
        if (known.size() > MOST_KEPT) known.values().removeIf(k -> k.skin().isDone());
        return known.compute(name.toLowerCase(Locale.ROOT), (key, before) -> {
            if (before != null && now - before.at() < KEPT_MILLIS && !before.skin().isCompletedExceptionally()) return before;
            return new Kept(CompletableFuture.supplyAsync(() -> {
                try {
                    return source.find(name);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }, asking), now);
        }).skin();
    }

    /** The account whose skin this player wears: their own name, unless they chose another with /skin. */
    private String account(String player) {
        return memory == null ? player : memory.account(player);
    }

    /** Not on the main thread. After password login, which decides which account a name is. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (Bukkit.getOnlineMode() || e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        PlayerProfile profile = e.getPlayerProfile();
        String account = account(e.getName());
        if (profile.hasTextures() || !SkinSource.possible(account) || others()) return;
        SkinSource.Skin skin = SkinSource.Skin.NONE;
        try {
            skin = skin(account).get(PATIENCE, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | java.util.concurrent.ExecutionException | java.util.concurrent.RejectedExecutionException ignored) {
            // A look is no reason to keep anybody waiting.
        }
        if (skin.value().isEmpty() && memory != null) skin = memory.skin(e.getName());
        else if (memory != null) memory.keep(e.getName(), account, skin);
        if (put(profile, skin)) e.setPlayerProfile(profile);
    }

    /** {@code /skin} looks the skin up again; {@code /skin <name>} wears the one of that Minecraft account from now on. */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only a player in the game has a skin.");
            return true;
        }
        String account = args.length > 0 ? args[0] : account(p.getName());
        if (args.length > 1 || !SkinSource.possible(account)) return false;
        if (others()) {
            Msg.err(p, "Another plugin looks after skins on this server.");
            return true;
        }
        Kept before = known.get(account.toLowerCase(Locale.ROOT));
        // Asked afresh, but not more than once a minute: Mojang stops answering a server that asks too often.
        if (before != null && System.currentTimeMillis() - before.at() > TimeUnit.MINUTES.toMillis(1)) known.remove(account.toLowerCase(Locale.ROOT));
        skin(account).whenComplete((skin, error) -> Tasks.sync(plugin, () -> {
            if (!p.isOnline()) return;
            if (error != null) Msg.err(p, "Mojang did not answer. Try again in a minute.");
            else {
                PlayerProfile profile = p.getPlayerProfile();
                if (!put(profile, skin)) {
                    Msg.err(p, "There is no Minecraft account with that name, so it has no skin.");
                    return;
                }
                p.setPlayerProfile(profile);
                if (memory != null) memory.keep(p.getName(), account, skin);
                Msg.ok(p, "Your skin is on.");
            }
        }));
        return true;
    }

    /** For an answer that took longer than the join. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String account = account(p.getName());
        if (Bukkit.getOnlineMode() || p.getPlayerProfile().hasTextures() || !SkinSource.possible(account) || others()) return;
        Kept kept = known.get(account.toLowerCase(Locale.ROOT));
        if (kept == null) return;
        kept.skin().thenAccept(skin -> Tasks.sync(plugin, () -> {
            if (!p.isOnline() || p.getPlayerProfile().hasTextures()) return;
            PlayerProfile profile = p.getPlayerProfile();
            if (!put(profile, skin)) return;
            p.setPlayerProfile(profile);
            if (memory != null) memory.keep(p.getName(), account, skin);
        }));
    }

    private static boolean put(PlayerProfile profile, SkinSource.Skin skin) {
        if (skin.value().isEmpty()) return false;
        profile.setProperty(new ProfileProperty("textures", skin.value(), skin.signature()));
        return true;
    }
}
