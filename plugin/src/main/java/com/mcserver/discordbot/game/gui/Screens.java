package com.mcserver.discordbot.game.gui;

import com.mcserver.discordbot.game.group.Clickable;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * What many {@link Dialogs} screens share: long lists, a screen with one line to type, choosing a player, and buttons
 * that run a command. Main thread.
 */
public final class Screens {

    private static final int PER_PAGE = 60;
    /** What fits in a field. */
    private static final int FIELD = 64;
    private static final long RETRY_TICKS = 5 * 20;

    private Screens() { }

    /** One button for each entry, a part of a long list at a time. {@code again} opens the same screen at another part. */
    public static <T> void list(Dialogs.Screen screen, List<T> all, int page, Consumer<T> button, IntConsumer again) {
        int pages = Paging.pageCount(all.size(), PER_PAGE);
        int now = Paging.clamp(page, pages);
        int from = Paging.start(now, PER_PAGE);
        all.subList(from, Math.min(all.size(), from + PER_PAGE)).forEach(button);
        if (now > 0) screen.button("Previous page", Material.ARROW, p -> again.accept(now - 1));
        if (now < pages - 1) screen.button("Next page", Material.ARROW, p -> again.accept(now + 1));
    }

    /**
     * One line to type.
     *
     * @param max the longest text that makes sense; what does not fit in a field can be typed in chat
     */
    public static void type(Player player, String title, String about, String label, String value, int max, String save, BiConsumer<Player, String> then, Consumer<Player> back) {
        type(player, title, about, label, value, max, save, then, back, screen -> { });
    }

    /** Whether {@link #type} shows a screen for this text; otherwise it asks in chat right away. */
    public static boolean fits(String value) {
        return Dialogs.supported() && value.length() <= FIELD;
    }

    /** @param more adds buttons of its own below */
    public static void type(Player player, String title, String about, String label, String value, int max, String save, BiConsumer<Player, String> then, Consumer<Player> back,
                            Consumer<Dialogs.Screen> more) {
        Consumer<Player> chat = p -> ChatPrompt.ask(p, label, text -> then.accept(p, text.isEmpty() ? value : text));
        if (!fits(value)) {
            chat.accept(player);
            return;
        }
        Dialogs.Screen screen = Dialogs.screen(title);
        if (about != null) screen.text(about);
        screen.field("text", label, value).submit(save, Material.LIME_DYE, (p, values) -> then.accept(p, values.getOrDefault("text", "")));
        if (max > FIELD) screen.button("Type a long text in chat", Material.OAK_SIGN, chat);
        more.accept(screen);
        screen.back(back).open(player);
    }

    /** Somebody by name: a click on who is online, or typed. */
    public static void player(Player viewer, String title, String save, Predicate<Player> fits, BiConsumer<Player, String> then, Consumer<Player> back) {
        Dialogs.Screen screen = Dialogs.screen(title).field("name", "Player name", "").submit(save, Material.LIME_DYE, (p, values) -> {
            String name = values.getOrDefault("name", "");
            if (name.isEmpty()) player(p, title, save, fits, then, back);
            else then.accept(p, name);
        });
        Bukkit.getOnlinePlayers().stream().filter(o -> o != viewer && viewer.canSee(o) && fits.test(o)).limit(PER_PAGE)
                .forEach(o -> screen.player(o.getName(), o.getName(), null, p -> then.accept(p, o.getName())));
        screen.back(back).open(viewer);
    }

    /**
     * Runs a command as if typed, without its slash, and opens the next screen once it had time to work, unless a
     * chest menu was closed meanwhile.
     */
    public static void run(Player player, String command, Consumer<Player> next) {
        Dialogs.keep(player);
        boolean chest = MenuManager.isOpen(player); // not after an answer in chat
        player.chat("/cubora:" + command);
        Bukkit.getScheduler().runTaskLater(JavaPlugin.getProvidingPlugin(Screens.class), () -> {
            if (player.isOnline() && (Dialogs.supported() || !chest || MenuManager.isOpen(player))) next.accept(player);
        }, 4);
    }

    /** Runs a command and closes the menu, for what happens in chat or somewhere else. */
    public static void leave(Player player, String command) {
        MenuManager.close(player);
        player.chat("/cubora:" + command);
    }

    /** Asks something the player did not call for: once no menu is in the way, and only while {@code open} says so. */
    public static void question(Player player, BooleanSupplier open, Runnable ask) {
        if (!player.isOnline() || !open.getAsBoolean()) return;
        InventoryType looking = player.getOpenInventory().getType();
        if (!Dialogs.isOpen(player) && (looking == InventoryType.CRAFTING || looking == InventoryType.CREATIVE)) ask.run();
        else Bukkit.getScheduler().runTaskLater(JavaPlugin.getProvidingPlugin(Screens.class), () -> question(player, open, ask), RETRY_TICKS);
    }

    /** Whether questions come as a screen for this player; otherwise they are lines in chat. */
    public static boolean asks(Player player) {
        return Dialogs.supported() && !Clickable.mustType(player);
    }
}
