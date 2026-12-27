package com.mcserver.discordbot.game.gui;

import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Screens of buttons, drawn by Minecraft itself (dialogs, Minecraft 1.21.6 and newer). An older server, or a client the
 * server cannot send one to, gets the same buttons as a chest menu in a glass frame.
 *
 * <pre>{@code
 * Dialogs.screen("Challenges")
 *        .text("Pick one")
 *        .button("Lava rises", Material.LAVA_BUCKET, p -> start(p, "lava"))
 *        .toggle("Glow", glow, p -> { flipGlow(p); open(p); })
 *        .back(p -> openRoot(p))
 *        .open(player);
 * }</pre>
 *
 * A button's action runs on the main thread when clicked. Check permissions inside the action: a screen can stay open
 * after a permission or a switch changed. To show a changed state, open the screen again from the action.
 */
public final class Dialogs implements CommandExecutor, Listener {

    /** The command behind the buttons. It does nothing without the key of a screen that is open for that player. */
    public static final String COMMAND = "menuclick";

    private record Button(String label, String state, boolean on, String tooltip, Material icon, Consumer<Player> action) { }

    private record Open(String key, List<Consumer<Player>> actions) { }

    private static final Map<UUID, Open> OPEN = new HashMap<>();
    private static Method createSender;
    private static boolean unsupported;

    /** One screen. Build it, then {@link #open}. */
    public static final class Screen {
        private final String title;
        private final List<String> body = new ArrayList<>();
        private final List<Button> buttons = new ArrayList<>();
        private Consumer<Player> back;
        private String close = "Close";
        private int columns = 1;

        private Screen(String title) {
            this.title = title;
        }

        /** A line of text above the buttons. */
        public Screen text(String line) {
            body.add(line);
            return this;
        }

        /** Buttons side by side, 1 by default. */
        public Screen columns(int n) {
            columns = Math.max(1, Math.min(4, n));
            return this;
        }

        public Screen button(String label, Material icon, Consumer<Player> action) {
            return button(label, null, icon, action);
        }

        public Screen button(String label, String tooltip, Material icon, Consumer<Player> action) {
            buttons.add(new Button(label, null, false, tooltip, icon, action));
            return this;
        }

        /** A button reading "label: ON" in green or "label: OFF" in red. */
        public Screen toggle(String label, boolean on, Consumer<Player> action) {
            buttons.add(new Button(label, on ? "ON" : "OFF", on, null, on ? Material.LIME_DYE : Material.GRAY_DYE, action));
            return this;
        }

        /** The button at the bottom that goes to the screen before. Without it, that button reads Close. */
        public Screen back(Consumer<Player> action) {
            back = action;
            return this;
        }

        /** What the bottom button reads when there is no screen to go back to. */
        public Screen closeLabel(String label) {
            close = label;
            return this;
        }

        public void open(Player player) {
            if (!show(player, this)) chest(player, this);
        }
    }

    public static Screen screen(String title) {
        return new Screen(title);
    }

    // ---- the dialog --------------------------------------------------------------------------------

    private static boolean show(Player player, Screen screen) {
        if (unsupported) return false;
        String key = Long.toHexString(ThreadLocalRandom.current().nextLong());
        List<Consumer<Player>> actions = new ArrayList<>();
        String json = json(player, screen, key, actions);
        try {
            if (createSender == null) createSender = org.bukkit.Server.class.getMethod("createCommandSender", Consumer.class);
            // A sender of its own, so that the console is not told about every menu.
            Consumer<Component> quiet = answer -> { };
            CommandSender sender = (CommandSender) createSender.invoke(Bukkit.getServer(), quiet);
            MenuManager.close(player);
            if (!Bukkit.dispatchCommand(sender, "minecraft:dialog show " + player.getName() + " " + json)) {
                Bukkit.getLogger().warning("[Cubora] This server refused a menu screen; chest menus from here on.");
                unsupported = true;
                return false;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Bukkit.getLogger().warning("[Cubora] No menu screens on this server, chest menus instead: "
                    + (e.getCause() == null ? e : e.getCause()));
            unsupported = true; // Older than 1.21.6: chest menus from here on.
            return false;
        }
        OPEN.put(player.getUniqueId(), new Open(key, actions));
        return true;
    }

    private static String json(Player player, Screen screen, String key, List<Consumer<Player>> actions) {
        Map<String, Object> root = map("type", "minecraft:multi_action", "title", Msg.tr(player, screen.title),
                "pause", false, "columns", screen.columns);
        if (!screen.body.isEmpty()) {
            List<Object> body = new ArrayList<>();
            for (String line : screen.body) {
                body.add(map("type", "minecraft:plain_message", "contents", Msg.tr(player, line), "width", 310));
            }
            root.put("body", body);
        }
        List<Object> buttons = new ArrayList<>();
        int width = screen.columns == 1 ? 250 : screen.columns == 2 ? 150 : 100;
        for (Button b : screen.buttons) {
            Map<String, Object> label = map("text", Msg.tr(player, b.label) + (b.state == null ? "" : ": "));
            if (b.state != null) {
                label.put("extra", List.of(map("text", Msg.tr(player, b.state), "color", b.on ? "green" : "red")));
            }
            Map<String, Object> button = button(label, width, key, actions, b.action);
            if (b.tooltip != null) button.put("tooltip", Msg.tr(player, b.tooltip));
            buttons.add(button);
        }
        if (buttons.isEmpty()) buttons.add(button(map("text", "OK"), width, key, actions, p -> { })); // a screen needs one
        root.put("actions", buttons);
        root.put("exit_action", button(map("text", Msg.tr(player, screen.back == null ? screen.close : "Back")), 200, key, actions,
                screen.back == null ? p -> { } : screen.back));
        return Json.write(root);
    }

    private static Map<String, Object> button(Map<String, Object> label, int width, String key, List<Consumer<Player>> actions,
                                              Consumer<Player> run) {
        Map<String, Object> click = map("type", "minecraft:run_command", "command", COMMAND + " " + key + " " + actions.size());
        actions.add(run);
        return map("label", label, "width", width, "action", click);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || args.length != 2) return true;
        Open open = OPEN.get(player.getUniqueId());
        if (open == null || !open.key.equals(args[0])) return true;
        int at;
        try {
            at = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            return true;
        }
        if (at < 0 || at >= open.actions.size()) return true;
        OPEN.remove(player.getUniqueId()); // a click closes the screen
        open.actions.get(at).accept(player);
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        OPEN.remove(event.getPlayer().getUniqueId());
    }

    /** Forgets every screen (a module was switched off, the plugin stops). */
    public static void forget() {
        OPEN.clear();
    }

    // ---- the chest menu for older versions ---------------------------------------------------------

    private static void chest(Player player, Screen screen) {
        List<MenuManager.Entry> entries = new ArrayList<>();
        List<String> lore = new ArrayList<>();
        for (String line : screen.body) lore.add("§7" + line);
        for (Button b : screen.buttons) {
            String name = "§f" + b.label + (b.state == null ? "" : ": " + (b.on ? "§a" : "§c") + b.state);
            List<String> about = lore;
            if (b.tooltip != null) {
                about = new ArrayList<>();
                for (String line : b.tooltip.split("\n")) about.addAll(LoreWrap.wrap("§7" + Msg.tr(player, line), 38));
            }
            ItemStack item = Items.make(b.icon == null ? Material.PAPER : b.icon, 1, name, about);
            entries.add(new MenuManager.Entry(item, click -> b.action.accept(player)));
        }
        if (screen.back != null) {
            entries.add(new MenuManager.Entry(Items.make(Material.SPECTRAL_ARROW, "§eBack"), click -> screen.back.accept(player)));
        }
        if (entries.size() > Layout.PER_SCREEN) MenuManager.open(player, MenuManager.paged(screen.title, entries));
        else MenuManager.open(player, MenuManager.framed(screen.title, () -> entries));
    }
}
