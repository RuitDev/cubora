package com.mcserver.discordbot.game.shop;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.ItemPicker;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Tabs;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The {@code shop} module: a server shop read from {@code gameplay.shop.items}. {@code /shop} opens a chest
 * with a tab for each category, and a click on an item asks how many to buy or sell; {@code /sell hand|all} sells
 * without the menu. Money moves through the ledger ({@code SHOP_BUY} / {@code SHOP_SELL}).
 *
 * <p>Ordering keeps items and money consistent: a purchase takes the money first and hands the items over only once
 * the ledger said yes (refunded if the buyer left meanwhile); a sale takes the items first and gives them back if the
 * payment fails. Only plain items sell (no names, enchantments or damage), so a worn tool never sells at full price.
 */
public final class ShopModule implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final GameConfig config;
    private final SettingsService settings;
    private final EconomyService economy;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private List<String> lastErrors = List.of();

    public ShopModule(Plugin plugin, GameConfig config, SettingsService settings, EconomyService economy) {
        this.plugin = plugin;
        this.config = config;
        this.settings = settings;
        this.economy = economy;
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    /** The shop as configured right now; problems are logged once per change. */
    List<ShopCatalog.Item> catalog() {
        ShopCatalog.Parsed parsed = ShopCatalog.parse(config.strings("shop.items"), ShopModule::isItem);
        if (!parsed.errors().equals(lastErrors)) {
            lastErrors = parsed.errors();
            for (String error : parsed.errors()) plugin.getLogger().warning("Shop item skipped: " + error);
        }
        return parsed.items();
    }

    private static boolean isItem(String name) {
        Material m = Material.matchMaterial(name);
        return m != null && m.isItem() && !m.isAir();
    }

    /** Module start: report config problems straight away rather than on first use. */
    public void start() {
        lastErrors = List.of();
        catalog();
    }

    public void clear() {
        busy.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use the shop.");
            return true;
        }
        if (command.getName().equalsIgnoreCase("sell")) {
            String mode = args.length == 0 ? "hand" : args[0].toLowerCase(Locale.ROOT);
            if (mode.equals("hand")) sellHand(player);
            else if (mode.equals("all")) sellAll(player);
            else Msg.info(sender, "Usage: /sell hand | /sell all");
            return true;
        }
        if (catalog().isEmpty()) {
            Msg.err(sender, "The shop has nothing for sale yet.");
            return true;
        }
        MenuManager.openItems(player, shop(player));
        return true;
    }

    private MenuManager.Page shop(Player player) {
        List<Tabs.Tab> tabs = new ArrayList<>();
        for (String category : catalog().stream().map(ShopCatalog.Item::category).distinct().toList()) {
            Material icon = Material.matchMaterial(catalog().stream().filter(i -> i.category().equals(category)).findFirst().orElseThrow().material());
            tabs.add(new Tabs.Tab(category.isEmpty() ? "Everything" : category, icon, () -> entries(player, category)));
        }
        Tabs[] page = new Tabs[1];
        page[0] = new Tabs("Shop", tabs, menu -> {
            int bottom = menu.bottomRow();
            Long balance = economy.balanceIfAvailable(player.getUniqueId());
            if (balance != null) menu.set(bottom + 2, Items.make(Material.SUNFLOWER, "§6" + fmt(balance)), null);
            if (settings.getBoolean("shop.sell")) menu.set(bottom + 6, Items.make(Material.HOPPER, "§eSell everything", "§7All you carry that the shop buys"), e -> sellEverything(player, page[0]));
        });
        return page[0];
    }

    private void sellEverything(Player player, MenuManager.Page shop) {
        long worth = 0;
        for (Sale s : sales(player)) worth += Math.max(0, ShopCatalog.total(s.item().sellCents(), s.amount()));
        long net = worth - ShopCatalog.tax(worth, settings.getInt("shop.sell-tax-percent"));
        if (net <= 0) {
            Msg.err(player, "You have nothing the shop buys.");
            return;
        }
        Dialogs.confirm(player, "Sell everything", "You get " + fmt(net) + ".", "Sell", p -> {
            Dialogs.keep(p);
            sell(p, sales(p), note -> {
                Msg.raw(p, note);
                if (p.isOnline()) MenuManager.openItems(p, shop);
            });
        }, p -> MenuManager.openItems(p, shop));
    }

    private boolean buys(ShopCatalog.Item item) {
        return settings.getBoolean("shop.sell") && item.sellable();
    }

    private boolean offers(ShopCatalog.Item item) {
        return settings.getBoolean("shop.buy") && item.buyable();
    }

    /** What the player gets for some of an item, after tax. */
    private long pays(ShopCatalog.Item item, int amount) {
        long gross = Math.max(0, ShopCatalog.total(item.sellCents(), amount));
        return gross - ShopCatalog.tax(gross, settings.getInt("shop.sell-tax-percent"));
    }

    private List<MenuManager.Entry> entries(Player player, String category) {
        List<MenuManager.Entry> out = new ArrayList<>();
        for (ShopCatalog.Item item : catalog()) {
            if (!item.category().equals(category) || !offers(item) && !buys(item)) continue;
            List<String> lore = new ArrayList<>();
            if (offers(item)) lore.add("§7Buy §a" + fmt(item.buyCents()));
            if (buys(item)) lore.add("§7Sell §e" + fmt(pays(item, 1)));
            Material material = Material.matchMaterial(item.material());
            out.add(new MenuManager.Entry(Items.make(material, 1, "§f" + ItemPicker.name(material), lore), e -> trade(player, item, MenuManager.current(player), null)));
        }
        return out;
    }

    /** A menu opened before the module was switched off must not keep trading. */
    private boolean closed(Player player) {
        if (settings.isModuleEnabled("shop")) return false;
        MenuManager.close(player);
        Msg.err(player, "The shop is closed.");
        return true;
    }

    /** One item: how many to buy or sell. Stays open for the next purchase. */
    private void trade(Player player, ShopCatalog.Item item, MenuManager.Page shop, String note) {
        if (!player.isOnline() || closed(player)) return;
        Material material = Material.matchMaterial(item.material());
        Consumer<String> again = said -> trade(player, item, shop, said);
        Long balance = economy.balanceIfAvailable(player.getUniqueId());
        int have = count(player.getInventory(), material);
        Dialogs.Screen screen = Dialogs.screen(ItemPicker.name(material)).item(new ItemStack(material))
                .text((balance == null ? "" : "Balance: §6" + fmt(balance) + "§r§7, ") + "you have §f" + have);
        if (note != null) screen.text(note);
        if (offers(item)) {
            int stack = material.getMaxStackSize();
            for (int n : stack >= 64 ? new int[] {1, 16, 64} : stack > 1 ? new int[] {1, stack} : new int[] {1}) {
                screen.button("Buy " + n + " for " + fmt(ShopCatalog.total(item.buyCents(), n)), Material.LIME_DYE, p -> {
                    Dialogs.keep(p);
                    buy(p, item, material, n, again);
                });
            }
            screen.field("amount", "Another amount", "").submit("Buy that many", Material.LIME_DYE, (p, values) -> {
                int n;
                try {
                    n = Integer.parseInt(values.getOrDefault("amount", ""));
                } catch (NumberFormatException e) {
                    n = 0;
                }
                Dialogs.keep(p);
                if (n < 1 || n > 36 * stack) {
                    again.accept("§cType a number from 1 to " + 36 * stack + ".");
                } else buy(p, item, material, n, again);
            });
        }
        if (buys(item) && have > 0) {
            for (int n : have == 1 ? new int[] {1} : new int[] {1, have}) {
                screen.button((n > 1 ? "Sell all " + n : "Sell 1") + " for " + fmt(pays(item, n)), Material.GOLD_INGOT, p -> {
                    Dialogs.keep(p);
                    sell(p, List.of(new Sale(item, material, n)), again);
                });
            }
        }
        screen.back(p -> MenuManager.openItems(p, shop)).open(player);
    }

    private void buy(Player player, ShopCatalog.Item item, Material material, int amount, Consumer<String> then) {
        if (closed(player)) return;
        if (!settings.getBoolean("shop.buy") || !item.buyable()) {
            then.accept("§cThat item can't be bought here.");
            return;
        }
        if (!player.hasPermission("cubora.shop")) {
            then.accept("§cYou don't have permission to use the shop.");
            return;
        }
        long cost = ShopCatalog.total(item.buyCents(), amount);
        if (cost <= 0) return;
        List<ItemStack> goods = new ArrayList<>();
        for (int left = amount; left > 0; left -= material.getMaxStackSize()) goods.add(new ItemStack(material, Math.min(left, material.getMaxStackSize())));
        if (!Inventories.canFit(player, goods)) {
            then.accept("§cMake room in your inventory first.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        String note = amount + "x " + item.material();
        String realm = Realm.at(id);
        economy.withdrawAsync(id, cost, "SHOP_BUY", note, ok -> {
            busy.remove(id);
            if (!ok) {
                then.accept("§cYou can't afford " + fmt(cost) + ".");
                return;
            }
            if (!player.isOnline() || !realm.equals(Realm.at(id))) {
                Realm.run(realm, () -> economy.depositAsync(id, cost, "SHOP_REFUND", "system", note + " (buyer left)", r -> { }));
                return;
            }
            Inventories.giveOrDrop(player, goods);
            then.accept("§aBought " + amount + " " + ItemPicker.name(material) + " for " + fmt(cost) + ".");
        });
    }

    private record Sale(ShopCatalog.Item item, Material material, int amount) { }

    private void sellHand(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        ShopCatalog.Item item = find(hand.getType());
        if (hand.getType().isAir() || item == null || !item.sellable()) {
            Msg.err(player, "The shop doesn't buy what you're holding.");
            return;
        }
        if (!plain(hand)) {
            Msg.err(player, "Only plain items sell (no names, enchantments or damage).");
            return;
        }
        sell(player, List.of(new Sale(item, hand.getType(), hand.getAmount())), note -> Msg.raw(player, note));
    }

    private void sellAll(Player player) {
        sell(player, sales(player), note -> Msg.raw(player, note));
    }

    /** Everything the player carries that the shop buys. */
    private List<Sale> sales(Player player) {
        List<Sale> sales = new ArrayList<>();
        for (ShopCatalog.Item item : catalog()) {
            if (!item.sellable()) continue;
            Material material = Material.matchMaterial(item.material());
            int have = count(player.getInventory(), material);
            if (have > 0) sales.add(new Sale(item, material, have));
        }
        return sales;
    }

    /** @param then hears how it went */
    private void sell(Player player, List<Sale> sales, Consumer<String> then) {
        if (closed(player)) return;
        if (!settings.getBoolean("shop.sell")) {
            then.accept("§cThe shop isn't buying anything right now.");
            return;
        }
        if (!player.hasPermission("cubora.shop.sell")) {
            then.accept("§cYou don't have permission to sell to the shop.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        long gross = 0;
        int count = 0;
        List<ItemStack> taken = new ArrayList<>();
        StringBuilder note = new StringBuilder();
        for (Sale sale : sales) {
            if (!sale.item().sellable() || sale.amount() <= 0) continue;
            int removed = remove(player.getInventory(), sale.material(), sale.amount());
            if (removed <= 0) continue;
            long value = ShopCatalog.total(sale.item().sellCents(), removed);
            if (value < 0 || gross + value > Money.MAX_CENTS) {
                Inventories.giveOrDrop(player, List.of(new ItemStack(sale.material(), removed)));
                continue;
            }
            taken.add(new ItemStack(sale.material(), removed));
            gross += value;
            count += removed;
            if (note.length() < 150) note.append(note.length() == 0 ? "" : ", ").append(removed).append("x ").append(sale.item().material());
        }
        if (gross <= 0) {
            busy.remove(id);
            then.accept("§cYou have nothing the shop buys.");
            return;
        }
        long tax = ShopCatalog.tax(gross, settings.getInt("shop.sell-tax-percent"));
        long net = gross - tax;
        int sold = count;
        String detail = note + (tax > 0 ? " (tax " + tax + " cents)" : "");
        if (net <= 0) {
            busy.remove(id);
            then.accept("§aSold " + sold + " items; the tax took all " + fmt(gross) + ".");
            return;
        }
        economy.depositAsync(id, net, "SHOP_SELL", "system", detail, result -> {
            busy.remove(id);
            if (result == null || !result.ok()) {
                if (player.isOnline()) Inventories.giveOrDrop(player, taken);
                then.accept("§cThe sale failed, so your items were given back.");
                return;
            }
            then.accept("§aSold " + sold + " items for " + fmt(net) + (tax > 0 ? " §7(" + fmt(tax) + " tax)" : "") + "§a.");
        });
    }

    private ShopCatalog.Item find(Material material) {
        for (ShopCatalog.Item item : catalog()) if (item.material().equals(material.name())) return item;
        return null;
    }

    private static boolean plain(ItemStack stack) {
        return stack != null && stack.isSimilar(new ItemStack(stack.getType()));
    }

    private static int count(PlayerInventory inventory, Material material) {
        if (material == null) return 0;
        int n = 0;
        for (ItemStack stack : inventory.getStorageContents()) if (stack != null && stack.getType() == material && plain(stack)) n += stack.getAmount();
        return n;
    }

    /** Removes up to {@code amount} plain items of {@code material} from storage slots; returns how many. */
    private static int remove(PlayerInventory inventory, Material material, int amount) {
        int left = amount;
        ItemStack[] contents = inventory.getStorageContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != material || !plain(stack)) continue;
            int take = Math.min(left, stack.getAmount());
            if (take == stack.getAmount()) contents[i] = null;
            else stack.setAmount(stack.getAmount() - take);
            left -= take;
        }
        inventory.setStorageContents(contents);
        return amount - left;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("sell") || args.length != 1) return List.of();
        String p = args[0].toLowerCase(Locale.ROOT);
        return List.of("hand", "all").stream().filter(s -> s.startsWith(p)).toList();
    }
}
