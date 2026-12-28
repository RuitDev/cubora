package com.mcserver.discordbot.game.orders;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.ItemPicker;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Tabs;
import com.mcserver.discordbot.game.prefs.Prefs;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The {@code orders} module: players say what they want to buy and for how much, others deliver it.
 * {@code /order} lists the orders, {@code /order <name>} searches them, {@code /order new} makes one and
 * {@code /order mine} shows your own. Only plain items trade.
 */
public final class OrdersModule implements CommandExecutor, TabCompleter {

    private static final String PERM = "cubora.orders";
    private static final String PERM_ADMIN = "cubora.orders.admin";

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final EconomyService economy;
    private final OrderStore store;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    public OrdersModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, EconomyService economy, OrderStore store) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.economy = economy;
        this.store = store;
    }

    public void clear() {
        busy.clear();
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    /** Asked at every click: a menu can outlive a switch or a permission. */
    private boolean allowed(Player player) {
        if (settings.isModuleEnabled("orders") && player.hasPermission(PERM)) return true;
        MenuManager.close(player);
        Msg.err(player, "Orders are closed to you.");
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use orders.");
            return true;
        }
        if (!allowed(player)) return true;
        if (args.length == 0) browse(player, View.ALL);
        else if (args[0].equalsIgnoreCase("mine")) browse(player, View.MINE);
        else if (args[0].equalsIgnoreCase("new")) {
            if (args.length == 4) create(player, args[1], args[2], args[3]);
            else pick(player);
        } else browse(player, View.ALL.search(String.join(" ", args[0].equalsIgnoreCase("search") ? java.util.Arrays.copyOfRange(args, 1, args.length) : args)));
        return true;
    }

    /** In which order the orders are listed. */
    private enum Sort {
        PRICE("Best price", Comparator.comparingLong(OrderStore.Order::price).reversed()),
        WORTH("Most money left", Comparator.comparingLong((OrderStore.Order o) -> o.price() * o.left()).reversed()),
        NEWEST("Newest", Comparator.comparingLong(OrderStore.Order::id).reversed());

        final String label;
        final Comparator<OrderStore.Order> order;

        Sort(String label, Comparator<OrderStore.Order> order) {
            this.label = label;
            this.order = order;
        }

        Sort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /** What part of the orders somebody looks at. */
    private record View(String search, boolean mine, Sort sort) {
        static final View ALL = new View("", false, Sort.PRICE);
        static final View MINE = new View("", true, Sort.PRICE);

        View search(String text) {
            return new View(text.trim(), false, sort);
        }
    }

    private void browse(Player player, View view) {
        if (!allowed(player)) return;
        String wanted = view.search().toUpperCase(Locale.ROOT).replace(' ', '_');
        Tasks.db(plugin, db, () -> Realm.in(Realm.of(player.getUniqueId()), () -> store.open(1000)), orders -> {
            if (orders == null || !player.isOnline()) return;
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (OrderStore.Order o : orders.stream().sorted(view.sort().order).toList()) {
                boolean own = o.owner().equals(player.getUniqueId());
                if (view.mine() ? !own : !wanted.isEmpty() && !o.material().contains(wanted)) continue;
                Material material = Material.matchMaterial(o.material());
                if (material == null) continue;
                entries.add(new MenuManager.Entry(Items.make(material, Math.min(o.left(), material.getMaxStackSize()), "§f" + ItemPicker.name(material), List.of(
                        "§a" + fmt(o.price()) + " §7each",
                        "§f" + o.filled() + "§7/§f" + o.wanted() + " §7delivered",
                        "§7By §f" + o.ownerName())), click -> choose(player, o, view)));
            }
            String title = view.mine() ? "Your orders" : view.search().isEmpty() ? "Orders" : "Orders: " + view.search();
            MenuManager.openItems(player, Tabs.one(title, entries, menu -> {
                if (entries.isEmpty()) {
                    menu.set(22, Items.make(Material.WRITABLE_BOOK, wanted.isEmpty() ? "§aMake the first order" : "§7Nobody wants that right now", "§7Say what you need and what you pay"), e -> pick(player));
                }
                int bottom = menu.bottomRow();
                menu.set(bottom + 1, Items.make(Material.OAK_SIGN, "§eSearch"), e -> search(player, view));
                menu.set(bottom + 2, Items.make(Material.COMPARATOR, "§eSort", "§f" + view.sort().label), e -> browse(player, new View(view.search(), view.mine(), view.sort().next())));
                menu.set(bottom + 4, Items.make(Material.WRITABLE_BOOK, "§aNew order"), e -> pick(player));
                menu.set(bottom + 6, view.mine() || !wanted.isEmpty() ? Items.make(Material.BOOK, "§eAll orders") : Items.make(Material.PLAYER_HEAD, "§eYour orders"),
                        e -> browse(player, view.mine() || !wanted.isEmpty() ? View.ALL : View.MINE));
                menu.set(bottom + 7, Items.make(Material.CHEST, "§eCollect", "§7What others brought you"), e -> {
                    MenuManager.close(player);
                    player.performCommand("collect");
                });
            }));
        });
    }

    private void search(Player player, View view) {
        Dialogs.screen("Search orders").field("name", "Item", view.search())
                .submit("Search", Material.OAK_SIGN, (p, values) -> {
                    Dialogs.keep(p);
                    browse(p, view.search(values.getOrDefault("name", "")));
                })
                .back(p -> {
                    Dialogs.keep(p);
                    browse(p, view);
                }).open(player);
    }

    private void choose(Player player, OrderStore.Order o, View view) {
        if (!allowed(player)) return;
        boolean own = o.owner().equals(player.getUniqueId());
        Material material = Material.matchMaterial(o.material());
        if (material == null) return;
        Dialogs.Screen screen = Dialogs.screen(ItemPicker.name(material)).item(new ItemStack(material))
                .text("§a" + fmt(o.price()) + " §7each, §f" + o.filled() + "§7/§f" + o.wanted() + " §7delivered")
                .text("§7Ordered by §f" + o.ownerName());
        if (!own) {
            int have = Math.min(o.left(), count(player, material));
            if (have > 0) {
                screen.button("Deliver " + have + " for " + fmt(o.price() * have), material, p -> fill(p, o.id(), material, have));
                int stack = Math.min(have, material.getMaxStackSize());
                if (stack < have) screen.button("Deliver " + stack + " for " + fmt(o.price() * stack), material, p -> fill(p, o.id(), material, stack));
            } else screen.text("§cYou carry none of it.");
        }
        if (own || player.hasPermission(PERM_ADMIN)) {
            screen.button("Cancel, " + fmt(o.price() * o.left()) + " goes back", Material.BARRIER, p -> cancel(p, o.id(), own));
        }
        screen.back(p -> {
            Dialogs.keep(p);
            browse(p, view);
        }).open(player);
    }

    private static boolean plain(ItemStack stack, Material material) {
        return stack != null && stack.getType() == material && stack.isSimilar(new ItemStack(material));
    }

    private static int count(Player player, Material material) {
        int n = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) if (plain(stack, material)) n += stack.getAmount();
        return n;
    }

    private static int take(Player player, Material material, int amount) {
        int left = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            if (!plain(contents[i], material)) continue;
            int n = Math.min(left, contents[i].getAmount());
            if (n == contents[i].getAmount()) contents[i] = null;
            else contents[i].setAmount(contents[i].getAmount() - n);
            left -= n;
        }
        player.getInventory().setStorageContents(contents);
        return amount - left;
    }

    private void giveBack(Player player, Material material, int amount) {
        for (int left = amount; left > 0; left -= material.getMaxStackSize()) {
            ItemStack stack = new ItemStack(material, Math.min(left, material.getMaxStackSize()));
            for (ItemStack rest : player.getInventory().addItem(stack).values()) player.getWorld().dropItem(player.getLocation(), rest);
        }
    }

    private void fill(Player player, long id, Material material, int amount) {
        if (!allowed(player) || !busy.add(player.getUniqueId())) return;
        UUID seller = player.getUniqueId();
        int taken = take(player, material, amount);
        if (taken == 0) {
            busy.remove(seller);
            return;
        }
        long now = Instant.now().getEpochSecond();
        Tasks.db(plugin, db, () -> {
            OrderStore.Order order = store.find(id);
            OrderStore.Result r = store.fill(id, seller, taken, now);
            return new Object[]{order, r};
        }, out -> {
            busy.remove(seller);
            OrderStore.Result r = out == null ? null : (OrderStore.Result) out[1];
            int used = r != null && r.ok() ? r.amount() : 0;
            if (used < taken) giveBack(player, material, taken - used);
            if (used == 0) {
                Msg.err(player, "That order is gone. Your items are back.");
                return;
            }
            economy.refreshNow(seller);
            Msg.ok(player, "Delivered " + used + " " + ItemPicker.name(material) + " for " + fmt(r.money()) + ".");
            OrderStore.Order order = (OrderStore.Order) out[0];
            Player owner = order == null ? null : Bukkit.getPlayer(order.owner());
            if (owner != null && Prefs.on(owner.getUniqueId(), Prefs.ORDER_ALERTS)) {
                Msg.ok(owner, player.getName() + " delivered " + used + " " + ItemPicker.name(material) + " to your order. /collect");
                Prefs.ding(owner);
            }
        });
    }

    private void cancel(Player player, long id, boolean own) {
        if (!allowed(player) || !own && !player.hasPermission(PERM_ADMIN)) return;
        if (!busy.add(player.getUniqueId())) return;
        Tasks.db(plugin, db, () -> {
            OrderStore.Order order = store.find(id);
            return new Object[]{order, store.cancel(id, player.getName())};
        }, out -> {
            busy.remove(player.getUniqueId());
            OrderStore.Result r = out == null ? null : (OrderStore.Result) out[1];
            if (r == null || !r.ok()) {
                Msg.err(player, "That order could not be cancelled.");
                return;
            }
            economy.refreshNow(((OrderStore.Order) out[0]).owner());
            Msg.ok(player, "Order cancelled, " + fmt(r.money()) + " went back.");
        });
    }

    private void pick(Player player) {
        if (!allowed(player)) return;
        ItemPicker.open(player, "What do you need?", (p, material) -> form(p, material, "64", "", null), p -> browse(p, View.ALL));
    }

    private void form(Player player, Material material, String amount, String price, String wrong) {
        if (!allowed(player)) return;
        Dialogs.Screen screen = Dialogs.screen("New order").item(new ItemStack(material))
                .text("§f" + ItemPicker.name(material)).text("The money is set aside until the order is delivered.");
        if (wrong != null) screen.text("§c" + wrong);
        screen.field("amount", "How many", amount).field("price", "Price for each", price)
                .submit("Order", Material.LIME_DYE, (p, values) -> {
                    String many = values.getOrDefault("amount", "");
                    String pay = values.getOrDefault("price", "");
                    Dialogs.keep(p);
                    create(p, material.name(), many, pay, no -> form(p, material, many, pay, no));
                })
                .back(this::pick).open(player);
    }

    /** Typed as one command. */
    private void create(Player player, String item, String amount, String price) {
        create(player, item, amount, price, no -> Msg.err(player, no));
    }

    /** @param refused hears why there is no order */
    private void create(Player player, String item, String amountText, String priceText, Consumer<String> refused) {
        if (!allowed(player)) return;
        Material material = Material.matchMaterial(item.trim().replace(' ', '_'));
        if (material == null || !material.isItem() || material.isAir()) {
            refused.accept("There is no item called " + item + ".");
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(amountText.trim());
        } catch (NumberFormatException e) {
            amount = 0;
        }
        OptionalLong price = Money.parse(priceText.trim());
        if (amount < 1 || amount > 100_000 || price.isEmpty() || price.getAsLong() <= 0) {
            refused.accept("Give an amount from 1 to 100000 and a price above 0.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        int wanted = amount;
        int max = (int) settings.getInt("orders.max-per-player");
        long now = Instant.now().getEpochSecond();
        String name = player.getName();
        Tasks.db(plugin, db, () -> store.create(id, name, material.name(), wanted, price.getAsLong(), max, now), r -> {
            busy.remove(id);
            if (r == null) refused.accept("The order could not be made (database error).");
            else if (r.status() == OrderStore.Status.LIMIT) refused.accept("You already have " + max + " open orders.");
            else if (r.status() == OrderStore.Status.INSUFFICIENT_FUNDS) refused.accept("That costs " + fmt(r.money()) + ", which you don't have.");
            else if (!r.ok()) refused.accept("That order is too large.");
            else {
                economy.refreshNow(id);
                Msg.ok(player, "Ordered " + wanted + " " + ItemPicker.name(material) + ". " + fmt(r.money()) + " is set aside until it is delivered.");
                browse(player, View.MINE);
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String start = args[0].toLowerCase(Locale.ROOT);
        return List.of("new", "mine", "search").stream().filter(s -> s.startsWith(start)).toList();
    }
}
