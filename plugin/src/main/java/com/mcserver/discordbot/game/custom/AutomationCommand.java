package com.mcserver.discordbot.game.custom;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.audit.AuditLog;
import com.mcserver.discordbot.game.gameevent.EventRules;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Screens;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Lookup;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.PlayerDirectory;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** {@code /automation}: make, change, try out and follow rules, by typing or in a menu. For staff. */
public final class AutomationCommand implements CommandExecutor, TabCompleter {

    public static final String ADMIN = "cubora.automation.admin";
    private static final List<String> SUBS = List.of("list", "info", "create", "when", "if", "do", "set", "test", "run", "pause", "resume", "history", "template", "copy", "again",
            "delete", "reload", "help");
    private static final List<String> OPTIONS = List.of("cooldown", "once", "limit-per-hour", "retries", "retry-wait", "missed", "timezone");

    private final Plugin plugin;
    private final Database db;
    private final AutomationModule module;
    private final CustomFile<Rule> rules;
    private final Editing<Rule> editing;
    private final Templates templates;
    private final PlayerDirectory directory;
    private final AuditLog audit;

    public AutomationCommand(Plugin plugin, Database db, AutomationModule module, Templates templates, PlayerDirectory directory, AuditLog audit) {
        this.plugin = plugin;
        this.db = db;
        this.module = module;
        this.rules = module.rules();
        this.templates = templates;
        this.directory = directory;
        this.audit = audit;
        this.editing = new Editing<>(rules, templates, "rule", Rule::steps, audit, () -> { });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            Msg.err(sender, "You don't have permission.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "" -> {
                if (sender instanceof Player p) listMenu(p);
                else list(sender);
            }
            case "list" -> list(sender);
            case "help" -> help(sender, id);
            case "reload" -> {
                boolean read = module.reload();
                templates.reload();
                if (read) Msg.ok(sender, "Read automations.yml again: " + count(rules.all().size()) + (rules.problems().isEmpty() ? "." : ", and " + rules.problems().size() + " that can't be read (/automation list)."));
                else Msg.err(sender, "automations.yml could not be read. The rules from before stay in use; see the console.");
            }
            case "create" -> {
                if (args.length < 3) Msg.info(sender, "Usage: /automation create <name> <when>. For example: /automation create night daily 21:00. /automation help when lists what can start a rule.");
                else {
                    // Off until it is finished, so a half-made rule never runs.
                    Rule r = editing.change(sender, id, true, "created", s -> {
                        s.set("enabled", false);
                        s.set("when", Lookup.rest(args, 2));
                    });
                    if (r != null) made(sender, r);
                }
            }
            case "template" -> {
                Rule r = editing.template(sender, "automation", args);
                if (r != null) {
                    editing.change(sender, r.id(), false, "off until resumed", s -> s.set("enabled", false));
                    made(sender, r);
                }
            }
            case "history" -> history(sender, id);
            default -> {
                if (!SUBS.contains(sub)) {
                    help(sender, "");
                    return true;
                }
                if (sub.equals("delete")) {
                    if (editing.delete(sender, id)) module.forget(id);
                    return true;
                }
                Rule r = rules.get(id);
                if (r == null) {
                    String problem = rules.problems().get(id);
                    Msg.err(sender, id.isEmpty() ? "Name a rule: /automation " + sub + " <rule>" : problem != null ? "The rule " + id + " can't be read: " + problem + "." : "There is no rule called " + id + ".");
                    return true;
                }
                one(sender, sub, r, args);
            }
        }
        return true;
    }

    private static String count(int n) {
        return n + (n == 1 ? " rule" : " rules");
    }

    private void made(CommandSender to, Rule r) {
        Msg.ok(to, "Made the rule " + r.id() + ". It is off until you start it with /automation resume " + r.id() + ".");
        Msg.info(to, (r.steps().isEmpty() ? "Add what it does with /automation do " + r.id() + " add <step>, then try it" : "Try it") + " with /automation test " + r.id() + ".");
        if (to instanceof Player p) ruleMenu(p, r.id());
    }

    private void one(CommandSender sender, String sub, Rule r, String[] args) {
        String id = r.id();
        String[] rest = args.length > 2 ? Arrays.copyOfRange(args, 2, args.length) : new String[0];
        switch (sub) {
            case "info" -> info(sender, r);
            case "when" -> {
                if (rest.length == 0) Msg.info(sender, "Usage: /automation when " + id + " <when>. /automation help when lists what can start a rule.");
                else if (editing.change(sender, id, false, "when " + String.join(" ", rest), s -> s.set("when", String.join(" ", rest))) != null) Msg.ok(sender, id + " now runs when: " + String.join(" ", rest) + ".");
            }
            case "if", "do" -> {
                Rule now = editing.change(sender, id, false, sub + " " + String.join(" ", rest), s -> Fields.edit(s, sub, rest));
                if (now != null) info(sender, now);
            }
            case "set" -> set(sender, id, rest);
            case "test" -> {
                Player p = who(sender, rest);
                for (String line : module.test(r, p)) Msg.info(sender, line);
                Msg.info(sender, "Nothing was done. /automation run " + id + " really does it.");
            }
            case "run" -> {
                if (!editing.may(sender, r)) {
                    Msg.err(sender, "It runs commands, and you need the permission " + Editing.COMMANDS + " for that.");
                    return;
                }
                String no = module.runNow(r, who(sender, rest), sender.getName());
                if (no != null) Msg.err(sender, "It did not run: " + no + ".");
                else {
                    audit.record(sender.getName(), "automation.run", id, String.join(" ", rest));
                    Msg.ok(sender, "Started " + id + ". /automation history " + id + " shows how it went.");
                }
            }
            case "pause", "resume" -> toggle(sender, r, sub.equals("resume"));
            case "copy" -> {
                if (rest.length != 1) Msg.info(sender, "Usage: /automation copy " + id + " <new name>");
                else {
                    Rule c = editing.copy(sender, id, rest[0].toLowerCase(Locale.ROOT));
                    if (c != null) {
                        editing.change(sender, c.id(), false, "off until resumed", s -> s.set("enabled", false));
                        made(sender, c);
                    }
                }
            }
            case "again" -> again(sender, id, rest);
            default -> help(sender, "");
        }
    }

    /** The player a rule is tried with: the one named, or whoever asks. */
    private static Player who(CommandSender sender, String[] rest) {
        return rest.length > 0 ? Bukkit.getPlayerExact(rest[0]) : sender instanceof Player p ? p : null;
    }

    private void toggle(CommandSender sender, Rule r, boolean on) {
        if (on) {
            if (!r.enabled() && editing.change(sender, r.id(), false, "switched on", s -> s.set("enabled", true)) == null) return;
            if (!editing.may(sender, r)) {
                Msg.err(sender, "It runs commands, and you need the permission " + Editing.COMMANDS + " for that.");
                return;
            }
            module.resume(r.id());
            audit.record(sender.getName(), "automation.resume", r.id(), "");
            Msg.ok(sender, r.id() + " is on." + (r.steps().isEmpty() ? " It has no steps yet, so it does nothing." : ""));
        } else {
            module.pause(r.id(), "paused by " + sender.getName());
            audit.record(sender.getName(), "automation.pause", r.id(), "");
            Msg.ok(sender, r.id() + " is paused. /automation resume " + r.id() + " starts it again.");
        }
    }

    private void set(CommandSender sender, String id, String[] rest) {
        String key = rest.length > 0 ? rest[0].toLowerCase(Locale.ROOT) : "";
        if (rest.length != 2 || !OPTIONS.contains(key)) {
            Msg.info(sender, "Usage: /automation set " + id + " <" + String.join("|", OPTIONS) + "> <value>, or default as the value.");
            return;
        }
        String v = rest[1];
        if (key.equals("once") && !v.equals("default") && !v.equals("yes") && !v.equals("no")) {
            Msg.err(sender, "Write yes or no.");
            return;
        }
        Object value = v.equals("default") ? null : key.equals("once") ? (Object) v.equals("yes") : v;
        if (editing.change(sender, id, false, key + " " + v, s -> s.set(key, value)) != null) Msg.ok(sender, id + ": " + key + " is now " + v + ".");
    }

    private void again(CommandSender sender, String id, String[] rest) {
        if (rest.length == 0) {
            Msg.info(sender, "Usage: /automation again " + id + " <player or everyone>: lets them have a once-only rule, or one with a cooldown, again.");
            return;
        }
        if (rest[0].equalsIgnoreCase("everyone")) {
            audit.record(sender.getName(), "automation.again", id, "everyone");
            module.again(id, null, n -> Msg.ok(sender, id + " can run again for " + n + (n == 1 ? " player." : " players.")));
            return;
        }
        Lookup.player(plugin, db, directory, sender, rest[0], known -> {
            audit.record(sender.getName(), "automation.again", id, known.name());
            module.again(id, known.uuid(), n -> Msg.ok(sender, n == 0 ? known.name() + " has not had it yet." : id + " can run again for " + known.name() + "."));
        });
    }

    // ---- showing

    private String status(Rule r) {
        String paused = module.paused(r);
        if (!paused.isEmpty()) return "§e" + paused;
        long next = module.nextAt(r);
        return "§aon" + (next > 0 ? "§7, next " + EventRules.show(next, module.zone(r)) + " (in " + Durations.format(next - AutomationModule.now()) + ")" : "");
    }

    private void list(CommandSender to) {
        if (rules.all().isEmpty() && rules.problems().isEmpty()) {
            Msg.info(to, "There are no rules yet. /automation template shows ready-made ones, /automation create <name> <when> starts your own.");
            return;
        }
        for (Rule r : rules.all().values()) Msg.info(to, "§f" + r.id() + " §7" + r.trigger().raw() + ": " + status(r));
        rules.problems().forEach((id, why) -> Msg.err(to, id + " can't be read: " + why));
    }

    private void info(CommandSender to, Rule r) {
        Msg.info(to, "§f" + r.id() + "§7: " + status(r));
        Msg.info(to, "When: §f" + r.trigger().raw());
        for (int i = 0; i < r.conditions().size(); i++) Msg.info(to, "If " + (i + 1) + ": §f" + r.conditions().get(i).raw());
        for (int i = 0; i < r.steps().size(); i++) Msg.info(to, "Do " + (i + 1) + ": §f" + r.steps().get(i).raw());
        if (r.steps().isEmpty()) Msg.info(to, "It has no steps yet: /automation do " + r.id() + " add <step>");
        List<String> limits = limits(r);
        if (!limits.isEmpty()) Msg.info(to, String.join(", ", limits) + ".");
        if (!module.skipped(r.id()).isEmpty()) Msg.info(to, "Last time it did not run: " + module.skipped(r.id()) + ".");
    }

    private static List<String> limits(Rule r) {
        List<String> out = new ArrayList<>();
        if (r.once()) out.add("Once per player");
        else if (r.cooldown() > 0) out.add("At most every " + Durations.format(r.cooldown()) + (r.trigger().kind().player ? " per player" : ""));
        if (r.perHour() > 0) out.add("at most " + r.perHour() + " times an hour");
        if (r.retries() > 0) out.add("tries again " + r.retries() + " times, every " + Durations.format(r.retryWait()));
        if (r.runMissed()) out.add("makes up for a missed time");
        if (r.zone() != null) out.add("time zone " + r.zone());
        return out;
    }

    private void history(CommandSender to, String rule) {
        Tasks.db(plugin, db, () -> module.store().history(rule.isEmpty() ? null : "rule:" + rule, 15), rows -> {
            if (rows == null || rows.isEmpty()) Msg.info(to, "Nothing has run yet.");
            else for (AutoStore.Run r : rows) Msg.info(to, line(r));
        });
    }

    private String line(AutoStore.Run r) {
        String colour = switch (r.result()) {
            case "DONE" -> "§a";
            case "FAILED" -> "§c";
            default -> "§e";
        };
        return EventRules.show(r.at(), module.zone(NO_ZONE)) + " §f" + r.source().substring(r.source().indexOf(':') + 1) + " " + colour + r.result().toLowerCase(Locale.ROOT) + "§7 "
                + r.detail() + " (" + r.cause() + (r.player().isEmpty() ? "" : ", " + r.player()) + ")";
    }

    private static final Rule NO_ZONE = new Rule("none", false, Trigger.parse("server-start"), List.of(), List.of(), 0, false, 0, 0, 0, false, null);

    private void help(CommandSender to, String about) {
        switch (about) {
            case "when" -> {
                for (Trigger.Kind k : Trigger.Kind.values()) if (k != Trigger.Kind.SCHEDULE) Msg.info(to, "§f" + k.id + " §7" + k.help + (k.values.isEmpty() ? "" : " §8{" + String.join("} {", k.values) + "}"));
                Msg.info(to, "§fA time§7: " + Schedule.HELP);
            }
            case "if" -> {
                for (Condition.Kind k : Condition.Kind.values()) Msg.info(to, "§f" + k.id() + " §7" + k.help);
                Msg.info(to, "Put §fnot§7 in front to turn one around.");
            }
            case "do" -> {
                for (Step.Kind k : Step.Kind.values()) Msg.info(to, "§f" + k.id() + " §7" + k.help);
                Msg.info(to, "Texts can use {player}, {world}, {level}, {balance}, {rank}, {playtime}, {online}, {max}, {time} and {date}, and colours like &a.");
            }
            default -> {
                Msg.info(to, "/automation opens the menu. /automation template <template> [name] makes a ready-made rule.");
                Msg.info(to, "/automation create <name> <when>, then if|do <name> add <line>, insert <n> <line>, remove <n> or move <n> <to>.");
                Msg.info(to, "/automation test|run <name> [player], pause|resume|info|delete <name>, history [name], copy <name> <new>, set <name> <option> <value>, again <name> <player>, reload.");
                Msg.info(to, "/automation help when, help if and help do list what you can write.");
            }
        }
    }

    // ---- the menu

    /** The permission is asked again on every screen. */
    private static boolean may(Player p) {
        return p.hasPermission(ADMIN);
    }

    private void listMenu(Player viewer) {
        if (!may(viewer)) return;
        Dialogs.Screen screen = Dialogs.screen("Automations");
        if (rules.all().isEmpty()) screen.text("When something happens, do something. There are no rules yet.");
        rules.problems().forEach((id, why) -> screen.text("§c" + id + " can't be read: " + why));
        for (Rule r : rules.all().values()) {
            screen.toggle(r.id(), "When: " + r.trigger().raw(), module.paused(r).isEmpty(), p -> ruleMenu(p, r.id()));
        }
        screen.button("New rule", Material.WRITABLE_BOOK, p -> newMenu(p, "", ""));
        screen.button("Ready-made rules", Material.BOOKSHELF, this::templateMenu).open(viewer);
    }

    private void newMenu(Player viewer, String name, String when) {
        Dialogs.screen("New rule").text("When does it run? For example: daily 21:00, or join.")
                .field("name", "Name", name).field("when", "When", when)
                .submit("Make it", Material.LIME_DYE, (p, v) -> {
                    String id = v.getOrDefault("name", "").strip().replace(' ', '-');
                    String typed = v.getOrDefault("when", "");
                    if (!may(p)) return;
                    if (id.isEmpty() || typed.isEmpty()) newMenu(p, id, typed);
                    else onCommand(p, null, "automation", ("create " + id + " " + typed).split(" "));
                })
                .button("What can start a rule", Material.BOOK, p -> helpMenu(p, "when", q -> newMenu(q, name, when)))
                .back(this::listMenu).open(viewer);
    }

    private void templateMenu(Player viewer) {
        Dialogs.Screen screen = Dialogs.screen("Ready-made rules");
        templates.list("rules").forEach((id, about) -> screen.button(id, about, Material.PAPER, p -> {
            if (!may(p)) return;
            String name = id;
            for (int i = 2; rules.get(name) != null || rules.problems().containsKey(name); i++) name = id + "-" + i;
            onCommand(p, null, "automation", new String[] {"template", id, name});
        }));
        screen.back(this::listMenu).open(viewer);
    }

    /** What can be written for {@code when}, {@code if} or {@code do}. */
    static void helpMenu(Player viewer, String about, Consumer<Player> back) {
        Dialogs.Screen screen = Dialogs.screen("What you can write");
        switch (about) {
            case "when" -> {
                screen.text("§fA time§7: " + Schedule.HELP);
                for (Trigger.Kind k : Trigger.Kind.values()) if (k != Trigger.Kind.SCHEDULE) screen.text("§f" + k.id + " §7" + k.help);
            }
            case "if" -> {
                for (Condition.Kind k : Condition.Kind.values()) screen.text("§f" + k.id() + " §7" + k.help);
            }
            default -> {
                for (Step.Kind k : Step.Kind.values()) screen.text("§f" + k.id() + " §7" + k.help);
            }
        }
        screen.back(back).open(viewer);
    }

    private void ruleMenu(Player viewer, String id) {
        Rule r = rules.get(id);
        if (!may(viewer)) return;
        if (r == null) {
            listMenu(viewer);
            return;
        }
        boolean on = module.paused(r).isEmpty();
        Dialogs.Screen screen = Dialogs.screen(id);
        if (!on && r.enabled()) screen.text(status(r));
        screen.toggle("Runs", on, p -> {
            if (may(p)) toggle(p, r, !on);
            ruleMenu(p, id);
        });
        screen.button("When: " + MenusModule.cut(r.trigger().raw()), Material.CLOCK, p -> whenMenu(p, r));
        screen.button("What it does (" + r.steps().size() + ")", Material.PAPER, p -> linesMenu(p, id, "do"));
        screen.button("Only if (" + r.conditions().size() + ")", Material.REPEATER, p -> linesMenu(p, id, "if"));
        screen.button("Try it", "Shows what would happen, without doing it.", Material.SPYGLASS, p -> {
            Dialogs.Screen result = Dialogs.screen("What would happen");
            module.test(r, p).forEach(result::text);
            result.back(q -> ruleMenu(q, id)).open(p);
        });
        screen.button("Run it now", Material.FIREWORK_ROCKET, p -> Dialogs.confirm(p, "Run it now?", "It really does its steps.", "Run it", q -> Screens.leave(q, "automation run " + id), q -> ruleMenu(q, id)));
        screen.button("Latest runs", Material.BOOK, p -> historyMenu(p, id));
        screen.button("Limits", limits(r).isEmpty() ? "None" : String.join("\n", limits(r)), Material.COMPARATOR, p -> limitsMenu(p, id));
        screen.button("§cDelete", Material.LAVA_BUCKET, p -> Dialogs.confirm(p, "Delete " + id + "?", "The rule is gone for good.", "§cDelete", q -> {
            if (may(q) && editing.deleteNow(q, id)) module.forget(id);
            listMenu(q);
        }, q -> ruleMenu(q, id)));
        screen.columns(1).back(this::listMenu).open(viewer);
    }

    private void whenMenu(Player viewer, Rule r) {
        Screens.type(viewer, "When does it run?", null, "When", r.trigger().raw(), 200, "Save", (p, text) -> {
            if (may(p) && !text.isEmpty()) editing.change(p, r.id(), false, "when " + text, s -> s.set("when", text));
            ruleMenu(p, r.id());
        }, p -> ruleMenu(p, r.id()), screen -> screen.button("What can start a rule", Material.BOOK, p -> helpMenu(p, "when", q -> whenMenu(q, r))));
    }

    private void historyMenu(Player viewer, String id) {
        Dialogs.keep(viewer);
        Tasks.db(plugin, db, () -> module.store().history("rule:" + id, 15), rows -> {
            if (!viewer.isOnline()) return;
            Dialogs.Screen screen = Dialogs.screen("Latest runs");
            if (rows == null || rows.isEmpty()) screen.text("It has not run yet.");
            else for (AutoStore.Run run : rows) screen.text(line(run));
            screen.back(p -> ruleMenu(p, id)).open(viewer);
        });
    }

    private void limitsMenu(Player viewer, String id) {
        Rule r = rules.get(id);
        if (r == null || !may(viewer)) return;
        boolean player = r.trigger().kind().player;
        Dialogs.Screen screen = Dialogs.screen("Limits");
        if (player) screen.toggle("Once per player", r.once(), p -> limit(p, id, "once", r.once() ? "no" : "yes"));
        screen.button("Wait between runs: " + (r.cooldown() > 0 ? Durations.format(r.cooldown()) : "none"), player ? "For each player" : null, Material.CLOCK,
                p -> typeLimit(p, id, "Wait between runs", "A time such as 5m or 1h", "cooldown"));
        screen.button("Runs per hour: " + (r.perHour() > 0 ? r.perHour() : "any"), Material.REPEATER, p -> typeLimit(p, id, "Runs per hour", "At most", "limit-per-hour"));
        screen.button("Tries after a failure: " + r.retries(), Material.REPEATER, p -> typeLimit(p, id, "Tries after a failure", "How often", "retries"));
        screen.button("Time zone: " + (r.zone() == null ? "the server's" : r.zone()), Material.COMPASS, p -> typeLimit(p, id, "Time zone", "Such as Europe/Berlin", "timezone"));
        screen.back(p -> ruleMenu(p, id)).open(viewer);
    }

    private void typeLimit(Player viewer, String id, String title, String label, String key) {
        Dialogs.screen(title).field("value", label, "")
                .submit("Save", Material.LIME_DYE, (p, v) -> limit(p, id, key, v.getOrDefault("value", "").isEmpty() ? "default" : v.get("value")))
                .button("No limit of its own", Material.PAPER, p -> limit(p, id, key, "default"))
                .back(p -> limitsMenu(p, id)).open(viewer);
    }

    private void limit(Player p, String id, String key, String value) {
        if (may(p)) set(p, id, new String[] {key, value});
        limitsMenu(p, id);
    }

    private List<String> lines(String id, String key) {
        Rule r = rules.get(id);
        if (r == null) return List.of();
        return key.equals("if") ? r.conditions().stream().map(Condition::raw).toList() : r.steps().stream().map(Step::raw).toList();
    }

    private void linesMenu(Player viewer, String id, String key) {
        boolean steps = key.equals("do");
        if (!may(viewer)) return;
        List<String> lines = lines(id, key);
        Dialogs.Screen screen = Dialogs.screen(steps ? "What it does" : "Only if");
        if (lines.isEmpty()) screen.text(steps ? "Nothing yet." : "No conditions: it always runs.");
        for (int i = 0; i < lines.size(); i++) {
            int n = i + 1;
            String line = lines.get(i);
            screen.button(n + ". " + MenusModule.cut(line), line, steps ? Material.PAPER : Material.REPEATER, p -> lineMenu(p, id, key, n, lines));
        }
        screen.button(steps ? "Add a step" : "Add a condition", Material.EMERALD, p -> Screens.type(p, steps ? "Add a step" : "Add a condition", null,
                steps ? "For example: message Welcome {player}!" : "For example: world world_nether", "", 200, "Add",
                (q, text) -> edit(q, id, key, lines, text.isEmpty() ? null : "add " + text), q -> linesMenu(q, id, key)));
        screen.button("What you can write", Material.BOOK, p -> helpMenu(p, key, q -> linesMenu(q, id, key)));
        screen.columns(1).back(p -> ruleMenu(p, id)).open(viewer);
    }

    private void lineMenu(Player viewer, String id, String key, int n, List<String> lines) {
        Dialogs.Screen screen = Dialogs.screen((key.equals("do") ? "Step " : "Condition ") + n).text(lines.get(n - 1));
        if (n > 1) screen.button("Move up", Material.ARROW, p -> edit(p, id, key, lines, "move " + n + " " + (n - 1)));
        if (n < lines.size()) screen.button("Move down", Material.ARROW, p -> edit(p, id, key, lines, "move " + n + " " + (n + 1)));
        screen.button("§cRemove", Material.BARRIER, p -> edit(p, id, key, lines, "remove " + n)).back(p -> linesMenu(p, id, key)).open(viewer);
    }

    /** @param seen the lines as they were shown: when somebody else changed them, a number means another line now */
    private void edit(Player p, String id, String key, List<String> seen, String words) {
        if (words != null && may(p) && lines(id, key).equals(seen)) editing.change(p, id, false, key + " " + words, s -> Fields.edit(s, key, words.split(" ")));
        linesMenu(p, id, key);
    }

    // ---- typing

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN)) return List.of();
        if (args.length == 1) return Lookup.matching(SUBS, args);
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "help" -> Lookup.matching(List.of("when", "if", "do"), args);
                case "template" -> Lookup.matching(with(templates.list("rules"), "save"), args);
                case "list", "reload", "create" -> List.of();
                case "delete" -> Lookup.matching(with(rules.problems(), rules.all().keySet().toArray(new String[0])), args);
                default -> Lookup.matching(rules.all().keySet(), args);
            };
        }
        boolean third = args.length == 3;
        return switch (sub) {
            case "create", "when" -> third ? Lookup.matching(whens(), args) : List.of();
            case "set" -> third ? Lookup.matching(OPTIONS, args) : args.length == 4 ? Lookup.matching(values(args[2]), args) : List.of();
            case "test", "run" -> third ? Lookup.matching(Lookup.onlineNames(), args) : List.of();
            case "again" -> {
                List<String> names = Lookup.onlineNames();
                names.add("everyone");
                yield third ? Lookup.matching(names, args) : List.of();
            }
            case "if", "do" -> third ? Lookup.matching(List.of("add", "insert", "remove", "move"), args)
                    : args.length == 4 && args[2].equals("add") || args.length == 5 && args[2].equals("insert") ? Lookup.matching(sub.equals("if") ? ifs() : dos(), args) : List.of();
            default -> List.of();
        };
    }

    private static List<String> with(Map<String, String> map, String... more) {
        List<String> out = new ArrayList<>(map.keySet());
        out.addAll(List.of(more));
        return out;
    }

    private static List<String> values(String option) {
        return switch (option) {
            case "once" -> List.of("yes", "no", "default");
            case "missed" -> List.of("skip", "run");
            case "limit-per-hour", "retries" -> List.of("0", "3", "default");
            case "timezone" -> List.of("Europe/London", "America/New_York", "default");
            default -> List.of("30s", "10m", "1h", "1d", "default");
        };
    }

    private static List<String> whens() {
        List<String> out = new ArrayList<>(List.of("every", "daily", "weekly", "monthly", "once"));
        for (Trigger.Kind k : Trigger.Kind.values()) if (k != Trigger.Kind.SCHEDULE) out.add(k.id);
        return out;
    }

    static List<String> ifs() {
        List<String> out = new ArrayList<>(List.of("not"));
        for (Condition.Kind k : Condition.Kind.values()) out.add(k.id());
        return out;
    }

    static List<String> dos() {
        return Arrays.stream(Step.Kind.values()).map(Step.Kind::id).toList();
    }
}
