package com.mcserver.discordbot.game.auction;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.Items;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.gui.Tabs;
import com.mcserver.discordbot.game.progress.Counters;
import com.mcserver.discordbot.game.progress.Deliveries;
import com.mcserver.discordbot.game.progress.Progression;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.progress.RewardSpec;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@code auction} module: the player auction house. {@code /ah} opens the listings (click a fixed-price item to buy
 * it, a bidding item to bid the minimum); {@code /ah sell <price>} and {@code /ah auction <start> [hours]} list the item
 * in your hand; {@code /ah bid|cancel|mine}. Bought and won items, and items that did not sell, arrive in the delivery
 * box ({@code /collect}), so nobody needs to be online. A timer ends listings whose time is up; it is the module.
 */
public final class AuctionModule implements CommandExecutor, TabCompleter {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final SettingsService settings;
    private final AuctionStore store;
    private final Deliveries deliveries;
    private final Progression progression;
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private BukkitTask timer;

    public AuctionModule(Plugin plugin, Database db, GameConfig config, SettingsService settings, AuctionStore store,
                         Deliveries deliveries, Progression progression) {
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.settings = settings;
        this.store = store;
        this.deliveries = deliveries;
        this.progression = progression;
    }

    public void start() {
        stop();
        timer = Bukkit.getScheduler().runTaskTimer(plugin, () -> db.async(this::settle), 20L * 30, 20L * 60);
    }

    public void stop() {
        if (timer != null) timer.cancel();
        timer = null;
        busy.clear();
    }

    private void settle() {
        List<AuctionStore.Settled> done = store.settle(now(), settings.getInt("auction.sale-tax-percent"));
        for (AuctionStore.Settled s : done) {
            if (s.winner() != null) {
                progression.add(s.seller(), Counters.AUCTION_SALES, 1);
                alert(s.seller(), "§a[Auction] Your " + s.summary() + " sold for " + fmt(s.price()) + ".");
                alert(s.winner(), "§a[Auction] You won " + s.summary() + ". Collect it with /collect.");
            } else {
                alert(s.seller(), "§7[Auction] Your " + s.summary() + " did not sell. It is waiting in /collect.");
            }
        }
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }

    private String fmt(long cents) {
        return Money.format(cents, config.currencySymbol());
    }

    /** Says something about an auction, unless the player switched those off in /settings. Any thread. */
    private void alert(java.util.UUID to, String message) {
        if (com.mcserver.discordbot.game.prefs.Prefs.on(to, com.mcserver.discordbot.game.prefs.Prefs.AUCTION_ALERTS)) progression.tell(to, message);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "browse" : args[0].toLowerCase(Locale.ROOT);
        if (!(sender instanceof Player player)) {
            Msg.err(sender, "Only players can use the auction house.");
            return true;
        }
        switch (sub) {
            case "browse", "list" -> browse(player);
            case "sell" -> list(player, args, false);
            case "auction" -> list(player, args, true);
            case "bid" -> {
                if (args.length != 3) {
                    Msg.info(sender, "Usage: /ah bid <id> <amount>");
                    break;
                }
                long id = parseId(args[1]);
                OptionalLong amount = Money.parse(args[2]);
                if (id < 0 || amount.isEmpty()) Msg.err(sender, "Usage: /ah bid <id> <amount>");
                else bid(player, id, amount.getAsLong());
            }
            case "cancel" -> {
                long id = args.length == 2 ? parseId(args[1]) : -1;
                if (id < 0) Msg.info(sender, "Usage: /ah cancel <id>");
                else cancel(player, id);
            }
            case "mine" -> mine(player);
            default -> Msg.info(sender, "Usage: /ah | sell <price> | auction <start> [hours] | bid <id> <amount> | cancel <id> | mine");
        }
        return true;
    }

    private static long parseId(String raw) {
        try {
            return Long.parseLong(raw.replace("#", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void list(Player player, String[] args, boolean bidding) {
        if (!player.hasPermission("cubora.auction.sell")) {
            Msg.err(player, "You don't have permission to sell on the auction house.");
            return;
        }
        if (args.length < 2 || args.length > (bidding ? 3 : 2)) {
            Msg.info(player, bidding ? "Usage: /ah auction <starting bid> [hours]" : "Usage: /ah sell <price>");
            return;
        }
        OptionalLong price = Money.parse(args[1]);
        long min = Math.max(1, settings.getInt("auction.min-price") * 100);
        if (price.isEmpty() || price.getAsLong() < min) {
            Msg.err(player, "The price must be at least " + fmt(min) + ".");
            return;
        }
        long maxHours = settings.getInt("auction.max-hours");
        long hours = settings.getInt("auction.default-hours");
        if (args.length == 3) {
            try {
                hours = Long.parseLong(args[2]);
            } catch (NumberFormatException e) {
                hours = -1;
            }
            if (hours < 1 || hours > maxHours) {
                Msg.err(player, "Hours must be between 1 and " + maxHours + ".");
                return;
            }
        }
        hours = Math.min(hours, maxHours);
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Msg.err(player, "Hold the item you want to sell.");
            return;
        }
        list(player, player.getInventory().getHeldItemSlot(), price.getAsLong(), hours, bidding, false);
    }

    /**
     * @param slot where the item is in their inventory
     * @param screen whether they came from the screens, and see the auction house next
     */
    private void list(Player player, int slot, long cents, long hours, boolean bidding, boolean screen) {
        ItemStack hand = player.getInventory().getItem(slot);
        if (hand == null || hand.getType().isAir()) return;
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        ItemStack item = hand.clone();
        String data = Inventories.encode(List.of(item));
        String summary = item.getAmount() + "x " + RewardSpec.pretty(item.getType().name());
        player.getInventory().setItem(slot, null); // the listing holds the item from now on
        long fee = cents * Math.max(0, Math.min(100, settings.getInt("auction.listing-fee-percent"))) / 100;
        int maxActive = (int) settings.getInt("auction.max-listings");
        long now = now();
        long expires = now + hours * 3600;
        String realm = Realm.at(id);
        Tasks.db(plugin, db, () -> store.list(id, player.getName(), data, summary, bidding, cents, fee, maxActive, now, expires), r -> {
            busy.remove(id);
            if (r == null || !r.ok()) {
                if (player.isOnline() && realm.equals(Realm.at(id))) Inventories.giveOrDrop(player, List.of(item));
                else db.async(() -> Realm.run(realm, () -> deliveries.store().add(id, data, "Listing refused", now())));
                if (screen && player.isOnline()) MenuManager.close(player);
                if (r == null) Msg.err(player, "Could not list it (database error). Your item was given back.");
                else if (r.status() == AuctionStore.Status.LIMIT) Msg.err(player, "You already have " + r.amount() + " listings. Your item was given back.");
                else Msg.err(player, "You can't afford the " + fmt(fee) + " listing fee. Your item was given back.");
                return;
            }
            Msg.ok(player, "Listed " + summary + " as #" + r.amount() + (bidding ? " with a starting bid of " : " for ") + fmt(cents)
                    + (fee > 0 ? " (fee " + fmt(fee) + ")" : "") + ".");
            if (screen && player.isOnline()) browse(player);
        });
    }

    private void browse(Player player) {
        browse(player, "", false);
    }

    /** @param own only their own listings */
    private void browse(Player player, String search, boolean own) {
        long now = now();
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        Tasks.db(plugin, db, () -> Realm.in(Realm.of(player.getUniqueId()), () -> store.active(now, 1000)), rows -> {
            if (!player.isOnline()) return;
            if (rows == null) {
                Msg.err(player, "Could not load the auction house.");
                return;
            }
            List<MenuManager.Entry> entries = new ArrayList<>();
            for (AuctionStore.Listing l : rows) {
                if (own ? !l.seller().equals(player.getUniqueId()) : !l.summary().toLowerCase(Locale.ROOT).contains(wanted)) continue;
                entries.add(new MenuManager.Entry(icon(l), e -> look(player, l)));
            }
            String title = own ? "Your listings" : wanted.isEmpty() ? "Auction house" : "Auction house: " + search.strip();
            MenuManager.openItems(player, Tabs.one(title, entries, menu -> {
                if (entries.isEmpty()) menu.set(22, Items.make(Material.GOLD_INGOT, "§eNothing here yet", "§7Click to sell something"), e -> offer(player));
                int bottom = menu.bottomRow();
                menu.set(bottom + 2, Items.make(Material.OAK_SIGN, "§eSearch"), e -> Dialogs.screen("Search").field("name", "Item", search.strip())
                        .submit("Search", Material.OAK_SIGN, (p, values) -> {
                            Dialogs.keep(p);
                            browse(p, values.getOrDefault("name", ""), false);
                        })
                        .back(p -> {
                            Dialogs.keep(p);
                            browse(p, search, own);
                        }).open(player));
                menu.set(bottom + 4, Items.make(Material.GOLD_INGOT, "§aSell an item"), e -> offer(player));
                boolean part = own || !wanted.isEmpty();
                menu.set(bottom + 6, part ? Items.make(Material.BOOK, "§eEverything") : Items.make(Material.PLAYER_HEAD, "§eYour listings"), e -> browse(player, "", !part));
                menu.set(bottom + 7, Items.make(Material.CHEST, "§eCollect", "§7What you bought or got back"), e -> {
                    MenuManager.close(player);
                    player.performCommand("collect");
                });
            }));
        });
    }

    /** Which of the things they carry to sell. */
    private void offer(Player player) {
        if (closed(player)) return;
        if (!player.hasPermission("cubora.auction.sell")) {
            MenuManager.close(player);
            Msg.err(player, "You don't have permission to sell on the auction house.");
            return;
        }
        List<MenuManager.Entry> entries = new ArrayList<>();
        ItemStack[] carried = player.getInventory().getStorageContents();
        for (int i = 0; i < carried.length; i++) {
            int slot = i;
            ItemStack item = carried[i];
            if (item != null && !item.getType().isAir()) entries.add(new MenuManager.Entry(item.clone(), e -> price(player, slot, item.clone(), "", null)));
        }
        MenuManager.openItems(player, Tabs.one("What do you sell?", entries, menu -> {
            if (entries.isEmpty()) menu.set(22, Items.make(Material.PAPER, "§7You carry nothing"), null);
            menu.set(menu.bottomRow() + 3, Items.make(Material.SPECTRAL_ARROW, "§eBack"), e -> browse(player));
        }));
    }

    private void price(Player player, int slot, ItemStack item, String typed, String wrong) {
        long percent = Math.max(0, Math.min(100, settings.getInt("auction.listing-fee-percent")));
        Dialogs.Screen screen = Dialogs.screen("Sell").item(item).text("§f" + item.getAmount() + "x " + RewardSpec.pretty(item.getType().name()));
        if (percent > 0) screen.text("Listing it costs " + percent + "% of the price.");
        if (wrong != null) screen.text("§c" + wrong);
        screen.field("price", "Price for all of it", typed)
                .submit("Sell for this price", Material.GOLD_INGOT, (p, values) -> put(p, slot, item, values.getOrDefault("price", ""), false))
                .submit("Let players bid from there", Material.CLOCK, (p, values) -> put(p, slot, item, values.getOrDefault("price", ""), true))
                .back(this::offer).open(player);
    }

    private void put(Player player, int slot, ItemStack item, String typed, boolean bidding) {
        if (closed(player)) return;
        OptionalLong price = Money.parse(typed);
        long min = Math.max(1, settings.getInt("auction.min-price") * 100);
        if (price.isEmpty() || price.getAsLong() < min) price(player, slot, item, typed, "The price must be at least " + fmt(min) + ".");
        else if (!item.equals(player.getInventory().getItem(slot))) offer(player); // they moved it meanwhile
        else {
            Dialogs.keep(player);
            list(player, slot, price.getAsLong(), Math.min(settings.getInt("auction.default-hours"), settings.getInt("auction.max-hours")), bidding, true);
        }
    }

    private boolean closed(Player player) {
        if (settings.isModuleEnabled("auction")) return false;
        MenuManager.close(player);
        Msg.err(player, "The auction house is closed.");
        return true;
    }

    private ItemStack icon(AuctionStore.Listing l) {
        ItemStack item;
        try {
            item = Inventories.decode(l.item()).get(0).clone();
        } catch (RuntimeException e) {
            item = new ItemStack(Material.BARRIER);
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            List<net.kyori.adventure.text.Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
            long left = Math.max(0, l.expiresAt() - now());
            String ends = left >= 3600 ? (left / 3600) + "h" : Math.max(1, left / 60) + "m";
            for (String line : l.bidding()
                    ? List.of("§8#" + l.id() + " by " + l.sellerName(), "§7Bid: §e" + fmt(l.bid() == null ? l.price() : l.bid())
                            + (l.bidderName() == null ? " §8(no bids)" : " §8(" + l.bidderName() + ")"),
                    "§7Ends in " + ends)
                    : List.of("§8#" + l.id() + " by " + l.sellerName(), "§7Price: §a" + fmt(l.price()), "§7Ends in " + ends)) {
                lore.add(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(line)
                        .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** One listing: buy it, bid on it, or take it back. */
    private void look(Player player, AuctionStore.Listing l) {
        if (closed(player)) return;
        Dialogs.Screen screen = Dialogs.screen(l.summary()).item(new ItemStack(icon(l).getType(), icon(l).getAmount())).text("Sold by §f" + l.sellerName());
        if (l.bidding()) screen.text(l.bid() == null ? "No bids yet" : "§e" + fmt(l.bid()) + " §7by §f" + l.bidderName());
        if (l.seller().equals(player.getUniqueId()) || player.hasPermission("cubora.auction.admin")) screen.button("Take it back", Material.BARRIER, p -> cancel(p, l.id()));
        if (!l.seller().equals(player.getUniqueId())) {
            if (l.bidding()) {
                long least = AuctionRules.minimumBid(l.price(), l.bid(), settings.getInt("auction.bid-step-percent"));
                screen.button("Bid " + fmt(least), Material.GOLD_INGOT, p -> bid(p, l.id(), least));
                screen.field("bid", "Your own bid", "").submit("Bid that much", Material.GOLD_INGOT, (p, values) -> {
                    OptionalLong amount = Money.parse(values.getOrDefault("bid", ""));
                    if (amount.isPresent()) bid(p, l.id(), amount.getAsLong());
                    else look(p, l);
                });
            } else screen.button("Buy for " + fmt(l.price()), Material.GOLD_INGOT, p -> buy(p, l.id()));
        }
        screen.back(p -> {
            Dialogs.keep(p);
            browse(p);
        }).open(player);
    }

    private void buy(Player player, long listing) {
        if (!player.hasPermission("cubora.auction.buy")) {
            Msg.err(player, "You don't have permission to buy on the auction house.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        long tax = settings.getInt("auction.sale-tax-percent");
        Tasks.db(plugin, db, () -> {
            AuctionStore.Listing l = store.find(listing);
            AuctionStore.Result r = store.buy(listing, id, tax, now());
            if (r.ok() && l != null) {
                progression.add(l.seller(), Counters.AUCTION_SALES, 1);
                alert(l.seller(), "§a[Auction] " + player.getName() + " bought your " + l.summary() + " for " + fmt(l.price()) + ".");
            }
            return r;
        }, r -> {
            busy.remove(id);
            if (r == null) {
                Msg.err(player, "Could not buy it (database error). Nothing was taken.");
                return;
            }
            switch (r.status()) {
                case OK -> {
                    Msg.ok(player, "Bought listing #" + listing + " for " + fmt(r.amount()) + ".");
                    if (player.isOnline()) deliveries.collect(player, false);
                }
                case INSUFFICIENT_FUNDS -> Msg.err(player, "You can't afford " + fmt(r.amount()) + ".");
                case OWN_LISTING -> Msg.err(player, "That's your own listing. Use /ah cancel " + listing + ".");
                default -> Msg.err(player, "That listing is no longer for sale.");
            }
        });
    }

    private void bid(Player player, long listing, long amount) {
        if (!player.hasPermission("cubora.auction.buy")) {
            Msg.err(player, "You don't have permission to bid.");
            return;
        }
        UUID id = player.getUniqueId();
        if (!busy.add(id)) return;
        long step = settings.getInt("auction.bid-step-percent");
        Tasks.db(plugin, db, () -> {
            AuctionStore.Listing before = store.find(listing);
            AuctionStore.Result r = store.bid(listing, id, player.getName(), amount, step, now(), 60);
            if (r.ok() && before != null && before.bidder() != null && !before.bidder().equals(id)) {
                alert(before.bidder(), "§e[Auction] You were outbid on " + before.summary() + " (#" + listing + "). Your "
                        + fmt(before.bid()) + " was refunded.");
            }
            return r;
        }, r -> {
            busy.remove(id);
            if (r == null) {
                Msg.err(player, "Could not bid (database error). Nothing was taken.");
                return;
            }
            switch (r.status()) {
                case OK -> Msg.ok(player, "You bid " + fmt(amount) + " on #" + listing + ". It is held until you are outbid or win.");
                case TOO_LOW -> Msg.err(player, "The lowest bid now is " + fmt(r.amount()) + ".");
                case INSUFFICIENT_FUNDS -> Msg.err(player, "You can't afford " + fmt(amount) + ".");
                case OWN_LISTING -> Msg.err(player, "You can't bid on your own listing.");
                case WRONG_KIND -> Msg.err(player, "That listing has a fixed price: click it in /ah to buy it.");
                default -> Msg.err(player, "That listing is no longer open.");
            }
        });
    }

    private void cancel(Player player, long listing) {
        boolean staff = player.hasPermission("cubora.auction.admin");
        UUID id = player.getUniqueId();
        Tasks.db(plugin, db, () -> store.cancel(listing, id, staff, now()), r -> {
            if (r == null) Msg.err(player, "Could not cancel (database error).");
            else if (r.ok()) {
                Msg.ok(player, "Listing #" + listing + " cancelled. The item is in /collect.");
                deliveries.collect(player, false);
            } else if (r.status() == AuctionStore.Status.HAS_BIDS) Msg.err(player, "Someone has bid on it, so it can't be cancelled.");
            else Msg.err(player, "You have no open listing #" + listing + ".");
        });
    }

    private void mine(Player player) {
        Tasks.db(plugin, db, () -> store.bySeller(player.getUniqueId()), rows -> {
            if (rows == null || rows.isEmpty()) {
                Msg.info(player, rows == null ? "Could not load your listings." : "You have no open listings.");
                return;
            }
            for (AuctionStore.Listing l : rows) {
                Msg.raw(player, "§7#" + l.id() + " §f" + l.summary() + " §8- " + (l.bidding()
                        ? "§ebid " + fmt(l.bid() == null ? l.price() : l.bid()) : "§a" + fmt(l.price())));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        String p = args[0].toLowerCase(Locale.ROOT);
        return List.of("sell", "auction", "bid", "cancel", "mine").stream().filter(s -> s.startsWith(p)).toList();
    }
}
