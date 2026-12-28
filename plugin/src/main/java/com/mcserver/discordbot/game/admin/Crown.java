package com.mcserver.discordbot.game.admin;

import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The golden crown before the name of the owner and of operators, above their head and in the player list, and what
 * somebody is told who was just made an operator. Looks once a second, since Minecraft has no event for it.
 */
public final class Crown implements Listener {

    static final String MARK = "\u265b";
    private static final String TEAM = "cbq_crown";
    /** Discord ranks above the head. The crown is the higher one. */
    private static final String RANKS = "cbr";
    private static final Component CROWN = Component.text(MARK + " ", NamedTextColor.GOLD);

    private final Plugin plugin;
    private final SettingsService settings;
    private final Predicate<Player> waiting;
    private final AdminMenu menu;
    private final NamespacedKey told;
    private static final Set<UUID> crowned = new HashSet<>();
    /** Players seen without operator rights since they joined. */
    private final Set<UUID> plain = new HashSet<>();

    /** @param waiting who has not logged in yet */
    public Crown(Plugin plugin, SettingsService settings, Predicate<Player> waiting, AdminMenu menu) {
        this.plugin = plugin;
        this.settings = settings;
        this.waiting = waiting;
        this.menu = menu;
        this.told = new NamespacedKey(plugin, "operator_told");
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::look, 20, 20);
    }

    public void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) if (crowned.contains(p.getUniqueId())) off(p);
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(TEAM);
        if (team != null) team.unregister();
    }

    private void look() {
        boolean shows = settings.getBoolean("groups.crown");
        String owner = settings.get("groups.owner");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (waiting.test(p)) continue;
            news(p);
            if (shows && (p.isOp() || owner != null && owner.strip().equalsIgnoreCase(p.getName()))) on(p);
            else if (crowned.contains(p.getUniqueId())) off(p);
        }
    }

    // ---- the mark

    private void on(Player p) {
        crowned.add(p.getUniqueId());
        // Nicknames, Discord ranks and the owner's prefix write there too.
        if (!text(p.playerListName()).contains(MARK)) p.playerListName(with(p, p.playerListName()));
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team now = board.getEntryTeam(p.getName());
        if (now != null && !now.getName().startsWith(RANKS)) return; // ours, or one that somebody else put them in
        Team team = board.getTeam(TEAM);
        if (team == null) {
            team = board.registerNewTeam(TEAM);
            team.prefix(CROWN);
        }
        team.addEntry(p.getName());
    }

    /** The name for the player list, with the crown if the player wears it. Main thread. */
    public static Component with(Player p, Component name) {
        return crowned.contains(p.getUniqueId()) ? CROWN.append(Component.empty().color(NamedTextColor.WHITE).append(name)) : name;
    }

    private void off(Player p) {
        crowned.remove(p.getUniqueId());
        if (text(p.playerListName()).contains(MARK)) p.playerListName(LegacyComponentSerializer.legacySection().deserialize(p.getDisplayName()));
        leave(p);
    }

    private static void leave(Player p) {
        Team team = Bukkit.getScoreboardManager().getMainScoreboard().getEntryTeam(p.getName());
        if (team != null && team.getName().equals(TEAM)) team.removeEntry(p.getName());
    }

    private static String text(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    // ---- the news

    private void news(Player p) {
        var data = p.getPersistentDataContainer();
        if (!p.isOp()) {
            plain.add(p.getUniqueId());
            data.remove(told);
            return;
        }
        boolean now = plain.remove(p.getUniqueId());
        if (data.has(told, PersistentDataType.BYTE)) return;
        data.set(told, PersistentDataType.BYTE, (byte) 1);
        Msg.ok(p, "You are an operator now: you can change everything on this server.");
        p.sendMessage(Component.text(Msg.tr(p, "Open the admin menu") + " (/admin)", NamedTextColor.GOLD).clickEvent(ClickEvent.runCommand("/admin")));
        // Made one while playing: they are waiting for it. Somebody who just joined has enough on the screen.
        if (now) Screens.question(p, p::isOp, () -> menu.open(p));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) {
        plain.remove(e.getPlayer().getUniqueId());
        if (crowned.remove(e.getPlayer().getUniqueId())) leave(e.getPlayer());
    }
}
