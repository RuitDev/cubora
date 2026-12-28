package com.mcserver.discordbot.game.gui;

import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.EventPriority;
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
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Screens of buttons, drawn by Minecraft itself (dialogs, Minecraft 1.21.6 and newer). An older server gets the same
 * buttons as a chest menu in a glass frame.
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
 * after a permission or a switch changed. The screen closes after a click unless the action opens another one, so to
 * show a changed state, open the screen again from the action. An action that opens the next screen a little later calls
 * {@link #keep}. Fields to fill in come with {@link Screen#field} and {@link Screen#submit}.
 */
public final class Dialogs implements CommandExecutor, Listener {

    /** The command behind the buttons. It does nothing without the key of a screen that is open for that player. */
    public static final String COMMAND = "menuclick";
    /** Between two answers of a form. Nobody has it on a keyboard. */
    static final String BETWEEN = "\u241f";
    /** From here on buttons stand in two columns when nobody chose otherwise. */
    private static final int ONE_COLUMN = 7;
    /** The height between the title and the bottom button of a window of usual size, in Minecraft's own pixels. */
    private static final int MIDDLE = 180;

    private record Button(String label, String state, boolean on, String tooltip, Material icon, String face, BiConsumer<Player, Map<String, String>> action, boolean form, String url) { }

    private record Field(String id, String label, String value, int length) { }

    private record Open(String key, List<BiConsumer<Player, Map<String, String>>> actions, List<Field> fields) { }

    private static final Map<UUID, Open> OPEN = new HashMap<>();
    /** Whose screen stays although nothing new was opened. */
    private static UUID kept;
    private static Method createSender;
    private static boolean unsupported;

    /** One screen. Build it, then {@link #open}. */
    public static final class Screen {
        private final String title;
        private final List<String> body = new ArrayList<>();
        private final List<Field> fields = new ArrayList<>();
        private final List<Button> buttons = new ArrayList<>();
        private ItemStack item;
        private Consumer<Player> back;
        private String close = "Close";
        private boolean stays;
        private int columns;

        private Screen(String title) {
            this.title = title;
        }

        /** A line of text above the buttons. */
        public Screen text(String line) {
            body.add(line);
            return this;
        }

        /** Shows an item above the text. */
        public Screen item(ItemStack shown) {
            item = shown;
            return this;
        }

        /** Buttons side by side. By itself: one column for a few buttons, two for more. */
        public Screen columns(int n) {
            columns = Math.max(1, Math.min(4, n));
            return this;
        }

        public Screen button(String label, Material icon, Consumer<Player> action) {
            return button(label, null, icon, action);
        }

        public Screen button(String label, String tooltip, Material icon, Consumer<Player> action) {
            buttons.add(new Button(label, null, false, tooltip, icon, null, (p, values) -> action.accept(p), false, null));
            return this;
        }

        /** A button that opens a web page; Minecraft asks the player first. In a chest menu it writes the link in the chat. */
        public Screen link(String label, String url, Material icon) {
            buttons.add(new Button(label, null, false, null, icon, null, (p, values) -> p.sendMessage(Component.text(url).clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(url))), false, url));
            return this;
        }

        /** A button with the face of a player. */
        public Screen player(String label, String name, String tooltip, Consumer<Player> action) {
            buttons.add(new Button(label, null, false, tooltip, Material.PLAYER_HEAD, name, (p, values) -> action.accept(p), false, null));
            return this;
        }

        /** A button reading "label: ON" in green or "label: OFF" in red. */
        public Screen toggle(String label, boolean on, Consumer<Player> action) {
            return toggle(label, null, on, action);
        }

        public Screen toggle(String label, String tooltip, boolean on, Consumer<Player> action) {
            buttons.add(new Button(label, on ? "ON" : "OFF", on, tooltip, on ? Material.LIME_DYE : Material.GRAY_DYE, null, (p, values) -> action.accept(p), false, null));
            return this;
        }

        /** A line to type in. {@code id} is letters only. */
        public Screen field(String id, String label, String value) {
            fields.add(new Field(id, label, value, 64));
            return this;
        }

        /** A button that hands over what was typed, by the fields' ids. */
        public Screen submit(String label, Material icon, BiConsumer<Player, Map<String, String>> action) {
            buttons.add(new Button(label, null, false, null, icon, null, action, true, null));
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

        /** A screen that Escape does not close, with a bottom button of its own. */
        public Screen leave(String label, Consumer<Player> action) {
            close = label;
            back = action;
            stays = true;
            return this;
        }

        public void open(Player player) {
            if (!show(player, this)) chest(player, this);
        }
    }

    public static Screen screen(String title) {
        return new Screen(title);
    }

    /** "Are you sure?" {@code no} goes back. */
    public static void confirm(Player player, String title, String what, String yes, Consumer<Player> then, Consumer<Player> no) {
        screen(title).text(what).button(yes, Material.LIME_DYE, then).back(no).open(player);
    }

    /** Whether players see these screens; otherwise they get chest menus. */
    public static boolean supported() {
        return !unsupported && Sprites.atLeast(1, 21, 6);
    }

    /** Whether one of these screens was opened for the player and not closed by the server. They may have pressed Escape. */
    static boolean isOpen(Player player) {
        return OPEN.containsKey(player.getUniqueId());
    }

    /** Called from an action whose next screen comes a little later: the screen stays until then. */
    public static void keep(Player player) {
        kept = player.getUniqueId();
    }

    /** Takes the screen away. */
    public static void close(Player player) {
        if (OPEN.remove(player.getUniqueId()) != null) send("minecraft:dialog clear " + player.getName());
    }

    // ---- the dialog --------------------------------------------------------------------------------

    private static boolean send(String command) {
        try {
            if (createSender == null) createSender = org.bukkit.Server.class.getMethod("createCommandSender", Consumer.class);
            // A sender of its own, so that the console is not told about every menu.
            Consumer<Component> quiet = answer -> { };
            return Bukkit.dispatchCommand((CommandSender) createSender.invoke(Bukkit.getServer(), quiet), command);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Bukkit.getLogger().warning("[Cubora] A menu screen failed: " + (e.getCause() == null ? e : e.getCause()));
            return false;
        }
    }

    private static boolean show(Player player, Screen screen) {
        if (!supported()) return false;
        String key = Long.toHexString(ThreadLocalRandom.current().nextLong());
        List<BiConsumer<Player, Map<String, String>>> actions = new ArrayList<>();
        if (!send("minecraft:dialog show " + player.getName() + " " + json(player, screen, key, actions))) {
            Bukkit.getLogger().warning("[Cubora] This server refused a menu screen; chest menus from here on.");
            unsupported = true;
            return false;
        }
        OPEN.put(player.getUniqueId(), new Open(key, actions, List.copyOf(screen.fields)));
        return true;
    }

    private static String json(Player player, Screen screen, String key, List<BiConsumer<Player, Map<String, String>>> actions) {
        int count = screen.buttons.size();
        int columns = screen.columns > 0 ? screen.columns : count > ONE_COLUMN ? 2 : 1;
        // The screen stays after a click, so that a switch can change without a flicker; a click that leads nowhere closes it.
        Map<String, Object> root = map("type", "minecraft:multi_action", "title", Msg.tr(player, screen.title),
                "pause", false, "can_close_with_escape", !screen.stays, "after_action", "none", "columns", columns);
        List<Object> body = new ArrayList<>();
        // Minecraft puts everything at the top of the screen. Empty lines above bring it to the middle.
        int empty = blankLines(screen.body.size(), screen.item != null, screen.fields.size(), (Math.max(1, count) + columns - 1) / columns);
        if (empty > 0) body.add(map("type", "minecraft:plain_message", "contents", map("text", " " + "\n ".repeat(empty - 1)), "width", 310));
        if (screen.item != null) {
            body.add(map("type", "minecraft:item", "item", map("id", screen.item.getType().getKey().toString(), "count", screen.item.getAmount()),
                    "show_tooltip", false, "width", 24, "height", 20));
        }
        for (String line : screen.body) {
            body.add(map("type", "minecraft:plain_message", "contents", map("text", Msg.tr(player, line), "color", "white"), "width", 310));
        }
        if (!body.isEmpty()) root.put("body", body);
        if (!screen.fields.isEmpty()) {
            List<Object> inputs = new ArrayList<>();
            for (Field f : screen.fields) {
                inputs.add(map("type", "minecraft:text", "key", f.id, "label", Msg.tr(player, f.label), "initial", f.value, "max_length", f.length, "width", 250));
            }
            root.put("inputs", inputs);
        }
        List<Object> buttons = new ArrayList<>();
        int width = columns == 1 ? 250 : columns == 2 ? 150 : 100;
        for (Button b : screen.buttons) {
            Map<String, Object> button = button(label(player, b), width, key, actions, b.action, b.form ? screen.fields : List.of());
            if (b.url != null) button.put("action", map("type", "minecraft:open_url", "url", b.url));
            if (b.tooltip != null && !b.tooltip.isBlank()) button.put("tooltip", Msg.tr(player, b.tooltip));
            buttons.add(button);
        }
        Map<String, Object> exit = button(map("text", Msg.tr(player, screen.back == null || screen.stays ? screen.close : "Back")), 200, key, actions,
                (p, values) -> { if (screen.back != null) screen.back.accept(p); }, List.of());
        if (buttons.isEmpty()) buttons.add(exit); // a screen needs a button
        else root.put("exit_action", exit);
        root.put("actions", buttons);
        return Json.write(root);
    }

    /** How many empty lines bring what is on the screen to its middle, on the smallest window that Minecraft lays out for. */
    static int blankLines(int texts, boolean item, int fields, int rows) {
        int used = texts * 19 + (item ? 30 : 0) + fields * 43 + rows * 22;
        return Math.max(0, (MIDDLE - used) / 2 / 9 - 1);
    }

    private static Map<String, Object> label(Player player, Button b) {
        List<Object> parts = new ArrayList<>();
        Map<String, Object> picture = b.face != null || b.icon == Material.PLAYER_HEAD ? Sprites.face(b.face != null ? b.face : player.getName()) : Sprites.of(b.icon);
        if (picture != null && b.state == null) {
            picture.put("color", "white");
            parts.add(picture);
            parts.add(map("text", " "));
        }
        parts.add(map("text", Msg.tr(player, b.label) + (b.state == null ? "" : ": ")));
        if (b.state != null) parts.add(map("text", Msg.tr(player, b.state), "color", b.on ? "green" : "red"));
        return map("text", "", "extra", parts);
    }

    private static Map<String, Object> button(Map<String, Object> label, int width, String key, List<BiConsumer<Player, Map<String, String>>> actions,
                                              BiConsumer<Player, Map<String, String>> run, List<Field> fields) {
        String command = COMMAND + " " + key + " " + actions.size();
        Map<String, Object> click;
        if (fields.isEmpty()) click = map("type", "minecraft:run_command", "command", command);
        else {
            StringBuilder all = new StringBuilder(command).append(' ');
            for (int i = 0; i < fields.size(); i++) all.append(i == 0 ? "" : BETWEEN).append("$(").append(fields.get(i).id).append(')');
            click = map("type", "minecraft:dynamic/run_command", "template", all.toString());
        }
        actions.add(run);
        return map("label", label, "width", width, "action", click);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    /** What was typed into {@code count} fields. Minecraft puts a backslash before quotes and backslashes. */
    static List<String> answers(String text, int count) {
        String[] parts = text.split(BETWEEN, -1);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(i < parts.length ? parts[i].replaceAll("\\\\([\\\\\"'])", "$1").strip() : "");
        return out;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player player) click(player, args);
        return true;
    }

    /** What a button of an open screen sent: its key, which button, and what was typed. */
    public static void click(Player player, String[] args) {
        if (args.length < 2) return;
        Open open = OPEN.get(player.getUniqueId());
        if (open == null || !open.key.equals(args[0])) return;
        int at;
        try {
            at = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            return;
        }
        if (at < 0 || at >= open.actions.size()) return;
        Map<String, String> values = new HashMap<>();
        if (args.length > 2) {
            List<String> typed = answers(String.join(" ", List.of(args).subList(2, args.length)), open.fields.size());
            for (int i = 0; i < typed.size(); i++) values.put(open.fields.get(i).id, typed.get(i));
        }
        kept = null;
        open.actions.get(at).accept(player, values);
        boolean stays = player.getUniqueId().equals(kept);
        kept = null;
        // Nothing new came: the click was the end of it.
        if (!stays && OPEN.get(player.getUniqueId()) == open) close(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        OPEN.remove(event.getPlayer().getUniqueId());
    }

    /** Minecraft closes every screen on the way to another world, and nobody tells the server when Escape did it. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent event) {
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
        if (!screen.body.isEmpty() || screen.item != null) {
            entries.add(new MenuManager.Entry(Items.make(screen.item == null ? Material.BOOK : screen.item.getType(), 1, "§f" + screen.title, lore), null));
        }
        for (Button b : screen.buttons) {
            String name = "§f" + b.label + (b.state == null ? "" : ": " + (b.on ? "§a" : "§c") + b.state);
            List<String> about = new ArrayList<>();
            if (b.tooltip != null) for (String line : b.tooltip.split("\n")) about.addAll(LoreWrap.wrap("§7" + Msg.tr(player, line), 38));
            ItemStack item = Items.make(b.icon == null ? Material.PAPER : b.icon, 1, name, about);
            entries.add(new MenuManager.Entry(item, click -> {
                if (b.form) ask(player, screen.fields, 0, new HashMap<>(), b.action);
                else b.action.accept(player, Map.of());
            }));
        }
        if (screen.back != null) {
            entries.add(new MenuManager.Entry(Items.make(Material.SPECTRAL_ARROW, "§eBack"), click -> screen.back.accept(player)));
        }
        if (entries.size() > Layout.PER_SCREEN) MenuManager.openItems(player, MenuManager.paged(screen.title, entries));
        else MenuManager.openItems(player, MenuManager.framed(screen.title, () -> entries));
    }

    /** The fields of a form one after the other, typed in chat. */
    private static void ask(Player player, List<Field> fields, int at, Map<String, String> values, BiConsumer<Player, Map<String, String>> then) {
        if (at == fields.size()) {
            then.accept(player, values);
            return;
        }
        ChatPrompt.ask(player, fields.get(at).label, text -> {
            values.put(fields.get(at).id, text.isEmpty() ? fields.get(at).value : text);
            ask(player, fields, at + 1, values, then);
        });
    }
}
