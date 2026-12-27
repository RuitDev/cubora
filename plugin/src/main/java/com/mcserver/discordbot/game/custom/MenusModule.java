package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.custom.MenuDef.Item;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The {@code menus} module: chest menus from {@code custom/menus.yml}, opened with {@code /menu <name>}, a custom command
 * or a rule. {@code /menu edit} changes one by clicking its slots. Main thread.
 */
public final class MenusModule implements CommandExecutor, TabCompleter {

    static final String ID = "menus";
    public static final String USE = "cubora.menus";
    public static final String ADMIN = "cubora.menus.admin";
    private static final long CLICK_MILLIS = 250;
    private static final List<String> STAFF = List.of("create", "edit", "item", "title", "rows", "permission", "template", "copy", "delete", "reload", "help");
    private static final List<String> OPTIONS = List.of("name", "icon", "amount", "lore", "do", "if", "cooldown", "once", "close", "move", "clear");

    private final Plugin plugin;
    private final Database db;
    private final CustomFile<MenuDef> file;
    private final AutoStore store;
    private final PlayerScripts scripts;
    private final Templates templates;
    private final Editing<MenuDef> editing;
    private final Map<UUID, Long> clicked = new HashMap<>();
    private boolean on;

    public MenusModule(Plugin plugin, Database db, CustomFile<MenuDef> file, AutoStore store, ScriptRunner runner, Templates templates, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.file = file;
        this.store = store;
        this.scripts = new PlayerScripts(plugin, db, store, runner);
        this.templates = templates;
        this.editing = new Editing<>(file, templates, "menu", m -> m.items().values().stream().flatMap(i -> i.steps().stream()).toList(), audit, () -> { });
        runner.menus(this::open);
    }

    public void start() {
        on = true;
        file.reload();
    }

    public void stop() {
        on = false;
        clicked.clear();
        scripts.runner.stop(ID, null, "the server or the module was stopped");
    }

    public boolean reload() {
        return file.reload();
    }

    /** Opens a menu. Answers why not, or null. */
    private String open(Player p, String id) {
        if (!on) return "menus are switched off";
        MenuDef def = file.get(id);
        if (def == null) return "there is no menu called " + id;
        if (!may(p, def)) {
            Msg.err(p, "You can't open that menu.");
            return null;
        }
        MenuManager.Page page = player -> {
            MenuDef now = file.get(id);
            return !on || now == null || !may(player, now) ? null : render(player, now);
        };
        // From one of these menus to the next there is a way back; from anywhere else it starts anew.
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof MenuManager.Menu) MenuManager.pushItems(p, page);
        else MenuManager.openItems(p, page);
        return null;
    }

    private static boolean may(Player p, MenuDef def) {
        return def.permission().isEmpty() || p.hasPermission(def.permission());
    }

    private MenuManager.Menu render(Player p, MenuDef def) {
        Map<String, String> v = scripts.runner.values(p, Map.of());
        MenuManager.Menu m = new MenuManager.Menu(Template.chat(def.title(), v), def.rows());
        for (Item i : def.items().values()) {
            if (scripts.fits(p, i.conditions())) m.set(i.slot() - 1, icon(i, v, List.of()), i.steps().isEmpty() ? null : e -> click((Player) e.getWhoClicked(), def.id(), i));
        }
        return m;
    }

    private static org.bukkit.inventory.ItemStack icon(Item i, Map<String, String> v, List<String> more) {
        List<String> lore = new ArrayList<>();
        for (String l : i.lore()) lore.add(Template.chat(l, v));
        lore.addAll(more);
        return Items.make(Material.matchMaterial(i.icon()), i.amount(), Template.chat(i.name(), v), lore);
    }

    private void click(Player p, String id, Item shown) {
        long now = System.currentTimeMillis();
        Long last = clicked.put(p.getUniqueId(), now);
        if (last != null && now - last < CLICK_MILLIS) return;
        // What was shown may have changed, and so may the player.
        MenuDef def = file.get(id);
        if (!on || def == null || !may(p, def) || !p.hasPermission(USE) || !shown.equals(def.items().get(shown.slot())) || !scripts.fits(p, shown.conditions())) {
            MenuManager.refresh(p);
            return;
        }
        // Opening another menu keeps this one behind its Back button.
        if (shown.close() && shown.steps().stream().noneMatch(s -> s.kind() == Step.Kind.MENU)) MenuManager.close(p);
        scripts.run(ID, "menu:" + id + "/" + shown.slot(), plain(shown.name(), def.title()), p, shown.steps(), shown.cooldown(), shown.once(), Map.of());
    }

    private static String plain(String name, String title) {
        String text = name.isBlank() ? title : name;
        return Template.chat(text, Map.of());
    }

    // ---- /menu

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (STAFF.contains(sub) && sender.hasPermission(ADMIN)) {
            staff(sender, sub, args);
            return true;
        }
        if (sub.isEmpty()) {
            List<String> names = file.all().values().stream().filter(m -> !(sender instanceof Player p) || may(p, m)).map(MenuDef::id).toList();
            // With one menu nobody has to know its name.
            if (names.size() == 1 && sender instanceof Player p && !sender.hasPermission(ADMIN)) open(p, names.get(0));
            else if (sender instanceof Player p && (!names.isEmpty() || sender.hasPermission(ADMIN))) {
                listMenu(p);
                return true;
            }
            else Msg.info(sender, names.isEmpty() ? "There are no menus." : "Menus: §f" + String.join("§7, §f", names) + "§7. Open one with /menu <name>.");
            if (sender.hasPermission(ADMIN)) {
                Msg.info(sender, "Staff: /menu create <name> <rows> <title>, /menu edit <name>, /menu template, /menu help.");
                file.problems().forEach((id, why) -> Msg.err(sender, id + " can't be read: " + why));
            }
            return true;
        }
        if (!(sender instanceof Player p)) {
            Msg.err(sender, "Only players can open a menu.");
            return true;
        }
        String no = open(p, sub);
        if (no != null) Msg.err(p, "That did not work: " + no + ".");
        return true;
    }

    private void staff(CommandSender by, String sub, String[] args) {
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 2);
        switch (sub) {
            case "reload" -> {
                templates.reload();
                if (reload()) Msg.ok(by, "Read menus.yml again.");
                else Msg.err(by, "menus.yml could not be read. The menus from before stay in use; see the console.");
            }
            case "create" -> {
                if (STAFF.contains(id)) {
                    Msg.err(by, "A menu can't have that name.");
                    return;
                }
                if (args.length < 4) Msg.info(by, "Usage: /menu create <name> <rows 1-6> <title>. For example: /menu create server 3 &8Server menu");
                else edited(by, editing.change(by, id, true, "created", s -> {
                    s.set("title", Lookup.rest(args, 3));
                    s.set("rows", args[2]);
                }), true);
            }
            case "title", "permission" -> {
                if (text.isEmpty()) Msg.info(by, "Usage: /menu " + sub + " " + (id.isEmpty() ? "<name>" : id) + " <" + sub + (sub.equals("title") ? ">" : " or none>"));
                else edited(by, editing.change(by, id, false, sub + " " + text, s -> s.set(sub, text.equals("none") ? null : text)), false);
            }
            case "rows" -> edited(by, editing.change(by, id, false, "rows " + text, s -> s.set("rows", text)), false);
            case "template" -> edited(by, editing.template(by, "menu", args), true);
            case "copy" -> edited(by, editing.copy(by, id, text.toLowerCase(Locale.ROOT)), true);
            case "delete" -> {
                MenuDef old = file.get(id);
                if (editing.delete(by, id) && old != null) for (int slot : old.items().keySet()) db.async(() -> store.forget("menu:" + id + "/" + slot));
            }
            case "edit" -> {
                if (!(by instanceof Player p) || file.get(id) == null) Msg.err(by, file.get(id) == null ? "Name a menu: /menu edit <name>" : "Only players can use the editor. /menu item changes slots by typing.");
                else MenuManager.openItems(p, editPage(id, 0));
            }
            case "item" -> item(by, id, args);
            default -> {
                Msg.info(by, "/menu create <name> <rows> <title>, edit <name>, title|rows|permission <name> <value>, template, copy <name> <new>, delete <name>, reload.");
                Msg.info(by, "/menu item <name> <slot> <" + String.join("|", OPTIONS) + "> <value>. lore, do and if take add <line>, insert <n> <line>, remove <n> or move <n> <to>; icon takes an item name or hand.");
                Msg.info(by, "Slots count from 1 at the top left. /automation help do lists the steps an item can do.");
            }
        }
    }

    private void edited(CommandSender to, MenuDef m, boolean open) {
        if (m == null) return;
        Msg.ok(to, "Saved the menu " + m.id() + ". Players open it with /menu " + m.id() + (m.permission().isEmpty() ? "." : " and need " + m.permission() + "."));
        if (open && to instanceof Player p) MenuManager.openItems(p, editPage(m.id(), 0));
    }

    private void item(CommandSender by, String id, String[] args) {
        String slot = args.length > 2 ? args[2] : "";
        String key = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "";
        String text = Lookup.rest(args, 4);
        if (!slot.matches("\\d{1,2}") || !OPTIONS.contains(key) || text.isEmpty() && !key.equals("clear")) {
            Msg.info(by, "Usage: /menu item <name> <slot> <" + String.join("|", OPTIONS) + "> <value>");
            return;
        }
        MenuDef m = changeItem(by, id, Integer.parseInt(slot), key, text);
        if (m == null) return;
        Msg.ok(by, "Slot " + slot + ": " + key + (text.isEmpty() ? "" : " " + text) + ".");
        Item i = m.items().get(Integer.parseInt(slot));
        String warning = i == null || !m.permission().isEmpty() ? null : PlayerScripts.warning(i.steps(), i.cooldown(), i.once());
        if (warning != null) Msg.info(by, warning);
        if (by instanceof Player p && !key.equals("clear") && !key.equals("move")) slotMenu(p, id, Integer.parseInt(slot));
    }

    /** One change to one slot. Null when it was refused. */
    private MenuDef changeItem(CommandSender by, String id, int slot, String key, String text) {
        MenuDef changed = editing.change(by, id, false, "slot " + slot + " " + key + " " + text, s -> {
            ConfigurationSection items = s.getConfigurationSection("items");
            if (items == null) items = s.createSection("items");
            String at = String.valueOf(slot);
            if (key.equals("clear")) {
                items.set(at, null);
                return;
            }
            if (key.equals("move")) {
                if (!text.matches("\\d{1,2}") || !items.contains(at) || items.contains(text)) throw new IllegalArgumentException("choose an empty slot for it");
                Map<String, Object> values = items.getConfigurationSection(at).getValues(true);
                CustomFile.fill(items.createSection(text), values);
                items.set(at, null);
                return;
            }
            ConfigurationSection i = items.getConfigurationSection(at);
            if (i == null) i = items.createSection(at);
            switch (key) {
                case "lore", "do", "if" -> Fields.edit(i, key, text.split(" "));
                case "icon" -> {
                    String icon = text;
                    if (text.equalsIgnoreCase("hand")) {
                        if (!(by instanceof Player p) || p.getInventory().getItemInMainHand().getType().isAir()) throw new IllegalArgumentException("hold the item in your hand first");
                        icon = p.getInventory().getItemInMainHand().getType().name();
                    }
                    i.set("icon", icon.toUpperCase(Locale.ROOT));
                }
                case "once", "close" -> {
                    if (!text.equals("yes") && !text.equals("no")) throw new IllegalArgumentException("write yes or no");
                    i.set(key, text.equals("yes"));
                }
                default -> i.set(key, text.equals("none") ? null : text);
            }
        });
        // Who already had it goes with the item.
        String source = "menu:" + id + "/";
        if (changed != null && key.equals("move")) db.async(() -> store.move(source + slot, source + text));
        if (changed != null && key.equals("clear")) db.async(() -> store.forget(source + slot));
        return changed;
    }

    // ---- the editor

    private void listMenu(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Menus");
        boolean admin = viewer.hasPermission(ADMIN);
        for (MenuDef m : file.all().values()) {
            if (may(viewer, m)) screen.button(plain("", m.title()).replaceAll("§.", ""), "/menu " + m.id(), Material.CHEST, p -> {
                String no = open(p, m.id());
                if (no != null) Msg.err(p, "That did not work: " + no + ".");
            });
        }
        if (admin) {
            file.problems().forEach((id, why) -> screen.text("§c" + id + " can't be read: " + why));
            if (!file.all().isEmpty()) screen.button("Change a menu", Material.WRITABLE_BOOK, this::changeMenu);
            screen.button("New menu", Material.EMERALD, p -> newMenu(p, "", ""));
            if (!templates.list("menus").isEmpty()) screen.button("Ready-made menus", Material.BOOKSHELF, this::templateMenu);
        }
        screen.open(viewer);
    }

    private void changeMenu(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Change which menu?");
        for (String id : file.all().keySet()) screen.button(id, Material.CHEST, p -> {
            if (p.hasPermission(ADMIN) && file.get(id) != null) MenuManager.openItems(p, editPage(id, 0));
        });
        screen.back(this::listMenu).open(viewer);
    }

    private void newMenu(Player viewer, String name, String title) {
        Dialogs.screen("New menu").field("name", "Name, for /menu <name>", name).field("title", "Title", title).field("rows", "Rows, 1 to 6", "3").submit("Make it", Material.LIME_DYE, (p, v) -> {
            String id = v.getOrDefault("name", "").strip().replace(' ', '-');
            String text = v.getOrDefault("title", "");
            if (!p.hasPermission(ADMIN)) return;
            if (id.isEmpty() || text.isEmpty()) newMenu(p, id, text);
            else staff(p, "create", ("create " + id + " " + v.getOrDefault("rows", "3").strip() + " " + text).split(" "));
        }).back(this::listMenu).open(viewer);
    }

    private void templateMenu(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Ready-made menus");
        templates.list("menus").forEach((id, about) -> screen.button(id, about, Material.PAPER, p -> {
            String name = id;
            for (int i = 2; file.get(name) != null || file.problems().containsKey(name); i++) name = id + "-" + i;
            if (p.hasPermission(ADMIN)) staff(p, "template", new String[] {"template", id, name});
        }));
        screen.back(this::listMenu).open(viewer);
    }

    /** The menu as it is, where a click opens a slot. {@code moving} is a slot that waits for its new place, or 0. */
    private MenuManager.Page editPage(String id, int moving) {
        return player -> {
            MenuDef def = file.get(id);
            if (def == null) return null;
            // As big as it can be, so the buttons for Back and Close never cover a slot that is being edited.
            MenuManager.Menu m = new MenuManager.Menu(moving > 0 ? "Choose the new place" : "Edit: " + id, Math.min(6, def.rows() + 1));
            for (int slot = 1; slot <= def.rows() * 9; slot++) {
                Item i = def.items().get(slot);
                int at = slot;
                m.set(slot - 1, i == null ? Items.make(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "§7Slot " + slot, moving > 0 ? "§eMove it here" : "§eClick to put something here")
                        : icon(i, Map.of("player", "{player}"), List.of("§8Slot " + slot, "§8" + i.steps().size() + " steps")), e -> {
                    if (!(e.getWhoClicked() instanceof Player p) || !p.hasPermission(ADMIN)) return;
                    if (moving == 0) {
                        MenuManager.close(p); // or the chest comes back when the screen closes
                        slotMenu(p, id, at);
                        return;
                    }
                    changeItem(p, id, moving, "move", String.valueOf(at));
                    MenuManager.openItems(p, editPage(id, 0));
                });
            }
            return m;
        };
    }

    private void slotMenu(Player viewer, String id, int slot) {
        MenuDef def = file.get(id);
        if (def == null || !viewer.hasPermission(ADMIN)) return;
        Item i = def.items().get(slot);
        Dialogs.Screen screen = Dialogs.screen("Slot " + slot);
        if (i == null) screen.text("Empty");
        else screen.item(icon(i, Map.of("player", "{player}"), List.of()));
        screen.button(i == null ? "Use the item in your hand" : "Icon: use the item in your hand", Material.ITEM_FRAME, p -> put(p, id, slot, "icon", "hand"));
        screen.button("Name" + (i == null || i.name().isBlank() ? "" : ": " + cut(i.name().strip())), Material.NAME_TAG, p -> Screens.type(p, "Name", null, "Colours work, such as &a", i == null ? "" : i.name().strip(), 200, "Save",
                (q, text) -> put(q, id, slot, "name", text.isEmpty() ? "none" : text), q -> slotMenu(q, id, slot)));
        screen.button("Text under the name" + (i == null ? "" : " (" + i.lore().size() + ")"), Material.WRITABLE_BOOK, p -> linesMenu(p, id, slot, "lore"));
        screen.button("What a click does" + (i == null ? "" : " (" + i.steps().size() + ")"), Material.PAPER, p -> linesMenu(p, id, slot, "do"));
        if (i != null) {
            screen.toggle("A click closes the menu", i.close(), p -> put(p, id, slot, "close", i.close() ? "no" : "yes"));
            screen.toggle("Once per player", i.once(), p -> put(p, id, slot, "once", i.once() ? "no" : "yes"));
            screen.button("Wait between clicks: " + (i.cooldown() > 0 ? com.mcserver.discordbot.game.util.Durations.format(i.cooldown()) : "none"), Material.CLOCK, p -> Screens.type(p, "Wait between clicks", null, "A time such as 5m or 1h, or none", "", 20, "Save",
                    (q, text) -> put(q, id, slot, "cooldown", text.isEmpty() ? "none" : text), q -> slotMenu(q, id, slot)));
            screen.button("Move to another slot", Material.ENDER_PEARL, p -> MenuManager.openItems(p, editPage(id, slot)));
            screen.button("§cEmpty this slot", Material.LAVA_BUCKET, p -> Dialogs.confirm(p, "Empty this slot?", "The item and what it does are gone.", "§cEmpty it", q -> {
                if (q.hasPermission(ADMIN)) changeItem(q, id, slot, "clear", "");
                MenuManager.openItems(q, editPage(id, 0));
            }, q -> slotMenu(q, id, slot)));
        }
        screen.columns(1).back(p -> MenuManager.openItems(p, editPage(id, 0))).open(viewer);
    }

    /** What fits on a button. */
    static String cut(String text) {
        return text.length() > 34 ? text.substring(0, 34) + "..." : text;
    }

    private void put(Player p, String id, int slot, String key, String text) {
        if (p.hasPermission(ADMIN)) changeItem(p, id, slot, key, text);
        slotMenu(p, id, slot);
    }

    private List<String> lines(String id, int slot, String key) {
        Item i = file.get(id) == null ? null : file.get(id).items().get(slot);
        return i == null ? List.of() : key.equals("lore") ? i.lore() : i.steps().stream().map(Step::raw).toList();
    }

    /** The lines under the name, or the steps of a click; a click on one removes it. */
    private void linesMenu(Player viewer, String id, int slot, String key) {
        boolean steps = key.equals("do");
        List<String> lines = lines(id, slot, key);
        String title = steps ? "What a click does" : "Text under the name";
        Dialogs.Screen screen = Dialogs.screen(title);
        for (int n = 1; n <= lines.size(); n++) {
            int at = n;
            String line = lines.get(n - 1);
            screen.button(n + ". " + cut(line), line, Material.PAPER, p -> Dialogs.confirm(p, "Remove this line?", line, "§cRemove", q -> {
                if (q.hasPermission(ADMIN) && lines(id, slot, key).equals(lines)) changeItem(q, id, slot, key, "remove " + at);
                linesMenu(q, id, slot, key);
            }, q -> linesMenu(q, id, slot, key)));
        }
        screen.button("Add a line", Material.EMERALD, p -> Screens.type(p, title, null, steps ? "For example: command spawn" : "Text", "", 200, "Add", (q, text) -> {
            if (q.hasPermission(ADMIN) && !text.isEmpty()) changeItem(q, id, slot, key, "add " + text);
            linesMenu(q, id, slot, key);
        }, q -> linesMenu(q, id, slot, key)));
        if (steps) screen.button("What you can write", Material.BOOK, p -> AutomationCommand.helpMenu(p, "do", q -> linesMenu(q, id, slot, key)));
        screen.columns(1).back(p -> slotMenu(p, id, slot)).open(viewer);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) {
            List<String> out = new ArrayList<>(file.all().values().stream().filter(m -> !(sender instanceof Player p) || may(p, m)).map(MenuDef::id).toList());
            if (admin) out.addAll(STAFF);
            return Lookup.matching(out, args);
        }
        if (!admin) return List.of();
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) return sub.equals("template") ? Lookup.matching(templates.list("menus").keySet(), args) : sub.equals("create") ? List.of() : Lookup.matching(file.all().keySet(), args);
        if (!sub.equals("item")) return List.of();
        if (args.length == 4) return Lookup.matching(OPTIONS, args);
        if (args.length == 5) {
            return Lookup.matching(switch (args[3]) {
                case "do", "if", "lore" -> List.of("add", "insert", "remove", "move");
                case "once", "close" -> List.of("yes", "no");
                case "icon" -> List.of("hand");
                default -> List.of();
            }, args);
        }
        if (args.length == 6 && args[4].equals("add")) return Lookup.matching(args[3].equals("do") ? AutomationCommand.dos() : args[3].equals("if") ? AutomationCommand.ifs() : Arrays.asList(), args);
        return List.of();
    }
}
