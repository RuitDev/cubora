package com.mcserver.discordbot.game.orders;

import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.ChatPrompt;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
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
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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

    private static String pretty(String material) {
        String s = material.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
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
        if (args.length == 0) browse(player, "", false);
        else if (args[0].equalsIgnoreCase("mine")) browse(player, "", true);
        else if (args[0].equalsIgnoreCase("new")) {
            if (args.length == 4) create(player, args[1], args[2], args[3]);
            else askItem(player);
        } else browse(player, String.join(" ", args[0].equalsIgnoreCase("search") ? java.util.Arrays.copyOfRange(args, 1, args.length) : args), false);
        return true;
    }

    private void browse(Player player, String search, boolean mine) {
        String wanted = search.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        Tasks.db(plugin, db, () -> store.open(1000), orders -> {
            if (orders == null || !player.isOnline()) return;
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (OrderStore.Order o : orders) {
                boolean own = o.owner().equals(player.getUniqueId());
                if (mine ? !own : !wanted.isEmpty() && !o.material().contains(wanted)) continue;
                Material material = Material.matchMaterial(o.material());
                if (material == null) continue;
                entries.add(new MenuManager.Entry(Items.make(material, 1, "§f" + pretty(o.material()), List.of(
                        "§a" + fmt(o.price()) + " §7each",
                        "§7Delivered §f" + o.filled() + " §7of §f" + o.wanted(),
                        "§7Ordered by §f" + o.ownerName(),
                        own ? "§eClick to manage" : "§eClick to deliver")), click -> choose(player, o)));
            }
            String title = mine ? "Your orders" : wanted.isEmpty() ? "Orders" : "Orders: " + search.trim();
            MenuManager.openItems(player, MenuManager.paged(title, () -> entries, menu -> {
                int bottom = menu.bottomRow();
                menu.set(bottom + 1, Items.make(Material.OAK_SIGN, "§eSearch"), e -> {
                    if (allowed(player)) ChatPrompt.ask(player, "Which item are you looking for?", text -> browse(player, text, false));
                });
                menu.set(bottom + 2, Items.make(Material.WRITABLE_BOOK, "§aNew order"), e -> askItem(player));
                menu.set(bottom + 6, mine ? Items.make(Material.BOOK, "§eAll orders") : Items.make(Material.CHEST, "§eYour orders"),
                        e -> browse(player, "", !mine));
                menu.set(bottom + 7, Items.make(Material.HOPPER, "§eCollect", "§7Items delivered to you (/collect)"), e -> {
                    MenuManager.close(player);
                    player.performCommand("collect");
                });
            }));
        });
    }

    private void choose(Player player, OrderStore.Order o) {
        if (!allowed(player)) return;
        boolean own = o.owner().equals(player.getUniqueId());
        Dialogs.Screen screen = Dialogs.screen(pretty(o.material()) + " - " + fmt(o.price()) + " each")
                .text("Delivered " + o.filled() + " of " + o.wanted() + ", ordered by " + o.ownerName());
        Material material = Material.matchMaterial(o.material());
        if (material == null) return;
        if (!own) {
            int have = Math.min(o.left(), count(player, material));
            if (have > 0) {
                screen.button("Deliver " + have + " for " + fmt(o.price() * have), material, p -> fill(p, o.id(), material, have));
                int stack = Math.min(have, material.getMaxStackSize());
                if (stack < have) screen.button("Deliver " + stack + " for " + fmt(o.price() * stack), material, p -> fill(p, o.id(), material, stack));
            } else {
                screen.text("You have no " + pretty(o.material()) + " with you.");
            }
        }
        if (own || player.hasPermission(PERM_ADMIN)) {
            screen.button("Cancel the order, " + fmt(o.price() * o.left()) + " goes back", Material.BARRIER, p -> cancel(p, o.id(), own));
        }
        screen.back(p -> browse(p, "", own)).open(player);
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
            Msg.ok(player, "Delivered " + used + " " + pretty(material.name()) + " for " + fmt(r.money()) + ".");
            OrderStore.Order order = (OrderStore.Order) out[0];
            Player owner = order == null ? null : Bukkit.getPlayer(order.owner());
            if (owner != null && Prefs.on(owner.getUniqueId(), Prefs.ORDER_ALERTS)) {
                Msg.ok(owner, player.getName() + " delivered " + used + " " + pretty(material.name()) + " to your order. /collect");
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

    private void askItem(Player player) {
        if (!allowed(player)) return;
        ChatPrompt.ask(player, "What do you want to buy? For example: diamond", item ->
                ChatPrompt.ask(player, "How many?", amount ->
                        ChatPrompt.ask(player, "How much do you pay for each one?", price -> create(player, item, amount, price))));
    }

    private void create(Player player, String item, String amountText, String priceText) {
        if (!allowed(player)) return;
        Material material = Material.matchMaterial(item.trim().replace(' ', '_'));
        if (material == null || !material.isItem() || material.isAir()) {
            Msg.err(player, "There is no item called " + item + ".");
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
            Msg.err(player, "Give an amount from 1 to 100000 and a price above 0.");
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
            if (r == null) Msg.err(player, "The order could not be made (database error).");
            else if (r.status() == OrderStore.Status.LIMIT) Msg.err(player, "You already have " + max + " open orders.");
            else if (r.status() == OrderStore.Status.INSUFFICIENT_FUNDS) Msg.err(player, "That costs " + fmt(r.money()) + ", which you don't have.");
            else if (!r.ok()) Msg.err(player, "That order is too large.");
            else {
                economy.refreshNow(id);
                Msg.ok(player, "Ordered " + wanted + " " + pretty(material.name()) + ". " + fmt(r.money()) + " is held until it is delivered.");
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
