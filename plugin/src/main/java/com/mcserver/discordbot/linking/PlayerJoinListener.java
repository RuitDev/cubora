package com.mcserver.discordbot.linking;

import com.mcserver.discordbot.game.login.LoginModule;
import com.mcserver.discordbot.game.util.JoinNotes;
import net.dv8tion.jda.api.JDA;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Keeps the last-known username per player up to date (used by account linking and {@code !stats}).
 * If a linked player changed their Minecraft name, their Discord nickname follows.
 * Also mentions {@code /link} to players who are not linked and have not said that they have no Discord account.
 */
public class PlayerJoinListener implements Listener {

    /** About 3 seconds, so the prompt is not buried under join spam. */
    private static final long PROMPT_DELAY_TICKS = 60L;

    private final JavaPlugin plugin;
    private final LinkStore linkStore;
    private final LinkPromptStore promptStore;
    private final Supplier<JDA> jda;
    private final NicknameSync names;
    private final boolean promptOnJoin;
    private final SharedLinks shared;

    public PlayerJoinListener(JavaPlugin plugin, LinkStore linkStore, LinkPromptStore promptStore,
                              Supplier<JDA> jda, NicknameSync names, boolean promptOnJoin, SharedLinks shared) {
        this.shared = shared;
        this.plugin = plugin;
        this.linkStore = linkStore;
        this.promptStore = promptStore;
        this.jda = jda;
        this.names = names;
        this.promptOnJoin = promptOnJoin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        linkStore.recordPlayerAsync(uuid, event.getPlayer().getName(),
                (discordId, newName) -> names.syncAll(discordId, newName));

        if (!promptOnJoin || !linkStore.policy().open()) return;
        // The lookup runs on the database thread; only the message itself goes back to the main thread.
        promptStore.shouldPromptAsync(linkStore, uuid, needsPrompt -> {
            if (!needsPrompt) return;
            try {
                Bukkit.getScheduler().runTaskLater(plugin, () -> sendPrompt(uuid, 0), PROMPT_DELAY_TICKS);
            } catch (IllegalStateException e) {
                // Plugin is shutting down - nothing to do.
            }
        });
    }

    private void sendPrompt(UUID uuid, int tries) {
        JDA api = jda.get();
        if (api == null || api.getStatus() != JDA.Status.CONNECTED) return; // no point offering a link the bot cannot complete
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return;
        if (LoginModule.waiting(player)) { // not before it is known who they are
            if (tries < 100) Bukkit.getScheduler().runTaskLater(plugin, () -> sendPrompt(uuid, tries + 1), PROMPT_DELAY_TICKS);
            return;
        }
        String name = player.getName();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String found = shared.offer(uuid, name);
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> {
                Player now = Bukkit.getPlayer(uuid);
                if (now != null) JoinNotes.add(now, found != null ? found : "Link your Discord: /link (no Discord account? /link none)");
            });
        });
    }
}
