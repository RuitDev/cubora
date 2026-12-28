package com.mcserver.discordbot.game.kit;

import com.mcserver.discordbot.game.Realm;
import com.mcserver.discordbot.db.Database;
import com.mcserver.discordbot.game.GameConfig;
import com.mcserver.discordbot.game.economy.EconomyService;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.gui.MenuManager;
import com.mcserver.discordbot.game.rank.Rank;
import com.mcserver.discordbot.game.rank.RankManager;
import com.mcserver.discordbot.game.util.Durations;
import com.mcserver.discordbot.game.util.Inventories;
import com.mcserver.discordbot.game.util.Money;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.game.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Claiming kits: permission, cooldown, price and inventory space are all checked before anything is given. */
public final class KitService implements Listener {

    private final Plugin plugin;
    private final Database db;
    private final GameConfig config;
    private final KitManager kits;
    private final KitStore store;
    private final EconomyService economy;
    private final RankManager ranks;
    /** Players with a claim in flight, so spamming /kit cannot double-claim. */
    private final Set<UUID> busy = new HashSet<>();

    public KitService(Plugin plugin, Database db, GameConfig config, KitManager kits, KitStore store, EconomyService economy,
                      RankManager ranks) {
        this.fresh = new org.bukkit.NamespacedKey(plugin, "kit_fresh");
        this.plugin = plugin;
        this.db = db;
        this.config = config;
        this.kits = kits;
        this.store = store;
        this.economy = economy;
        this.ranks = ranks;
    }

    public KitManager kits() {
        return kits;
    }

    public KitStore store() {
        return store;
    }

    public boolean mayUse(Player player, KitManager.Kit kit) {
        return !kit.permissionRequired() || player.hasPermission(kit.permission()) || player.hasPermission("cubora.kit.*");
    }

    /**
     * Whether the player's rank is high enough for the kit's {@code rank:} (a kit with none always passes).
     * {@code cubora.kit.bypass-rank} skips the check, because an operator is not ranked unless given a rank permission.
     */
    public boolean rankAllows(Player player, KitManager.Kit kit) {
        if (kit.rank() == null || player.hasPermission("cubora.kit.bypass-rank")) return true;
        return KitSpec.rankAllows(ranks.all(), ranks.rankOf(player), kit.rank());
    }

    /** The kit's required rank as players see it (its {@code display}), for messages. */
    private String rankName(KitManager.Kit kit) {
        return ranks.all().find(kit.rank()).map(Rank::display).orElse(kit.rank());
    }

    /** True when claiming costs this player money. */
    private static boolean mustPay(Player player, KitManager.Kit kit) {
        return kit.price() > 0 && !player.hasPermission("cubora.kit.free");
    }

    /** A player-initiated claim. */
    public void claim(Player player, KitManager.Kit shown) {
        if (!config.kitsEnabled()) {
            Msg.err(player, "Kits are turned off on this server.");
            return;
        }
        // A menu can stay open across /cubora reload: always claim the kit as it is defined now.
        KitManager.Kit kit = kits.get(shown.id());
        if (kit == null) {
            Msg.err(player, "The " + shown.id() + " kit no longer exists.");
            return;
        }
        if (!mayUse(player, kit)) {
            Msg.err(player, "You don't have access to the " + kit.id() + " kit.");
            return;
        }
        if (!rankAllows(player, kit)) {
            Msg.err(player, "The " + kit.id() + " kit needs the " + rankName(kit) + " rank or higher.");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!busy.add(uuid)) {
            Msg.err(player, "Hold on - your last kit is still being processed.");
            return;
        }
        Tasks.db(plugin, db, () -> store.claims(uuid), claims -> {
            if (claims == null) {
                busy.remove(uuid);
                Msg.err(player, "Could not check your kit history - try again.");
                return;
            }
            Long last = claims.get(kit.id().toLowerCase(Locale.ROOT));
            long left = KitCooldown.remaining(last, kit.cooldownSeconds(), Instant.now().getEpochSecond());
            if (left == KitCooldown.ONCE && !player.hasPermission("cubora.kit.bypass-cooldown")) {
                busy.remove(uuid);
                Msg.err(player, "You've already used the " + kit.id() + " kit (it can only be claimed once).");
                return;
            }
            if (left > 0 && !player.hasPermission("cubora.kit.bypass-cooldown")) {
                busy.remove(uuid);
                Msg.err(player, "The " + kit.id() + " kit is ready again in " + Durations.format(left) + ".");
                return;
            }
            deliver(player, kit, true, "");
        });
    }

    /** Space check, payment, hand-over, claim record. Runs on the main thread; clears the busy flag when done. */
    private void deliver(Player player, KitManager.Kit kit, boolean charge, String where) {
        UUID uuid = player.getUniqueId();
        if (!player.isOnline()) {
            busy.remove(uuid);
            return;
        }
        if (!Inventories.canFit(player, kit.items())) {
            busy.remove(uuid);
            Msg.err(player, "Not enough room in your inventory for the " + kit.id() + " kit. Make some space and try again.");
            return;
        }
        long price = charge && mustPay(player, kit) ? KitSpec.cents(kit.price()) : 0;
        if (price <= 0) {
            hand(player, kit, where);
            return;
        }
        if (!config.economyEnabled()) {
            // The ledger is switched off: charging into it would be invisible to the player and to staff.
            busy.remove(uuid);
            Msg.err(player, "The " + kit.id() + " kit costs money, and the economy is turned off, so it can't be claimed.");
            return;
        }
        String realm = Realm.at(uuid);
        economy.withdrawAsync(uuid, price, "KIT", "Kit " + kit.id(), ok -> {
            if (!ok) {
                busy.remove(uuid);
                if (player.isOnline()) {
                    Msg.err(player, "The " + kit.id() + " kit costs " + Money.format(price, config.currencySymbol())
                            + " and the payment was not accepted. Check /balance.");
                }
                return;
            }
            if (!player.isOnline() || !realm.equals(Realm.at(uuid)) || !Inventories.canFit(player, kit.items())) {
                // Space vanished between the check and the payment: give the money back.
                Realm.run(realm, () -> economy.depositAsync(uuid, price, "REFUND", "system", "Kit " + kit.id(), r -> { }));
                busy.remove(uuid);
                if (player.isOnline()) Msg.err(player, "Your inventory filled up - you were refunded.");
                return;
            }
            hand(player, kit, where);
            Msg.info(player, "Charged " + Money.format(price, config.currencySymbol()) + ".");
        });
    }

    private void hand(Player player, KitManager.Kit kit, String where) {
        UUID uuid = player.getUniqueId();
        try {
            for (ItemStack item : kit.items()) {
                for (ItemStack rest : player.getInventory().addItem(item.clone()).values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), rest); // should not happen after canFit
                }
            }
            // Recorded before the commands run: a command that fails must not leave a kit that can be claimed again.
            long now = Instant.now().getEpochSecond();
            db.async(() -> store.recordClaim(uuid, kit.id() + where, now));
            for (String template : kit.commands()) {
                String line = KitSpec.renderCommand(template, player.getName());
                try {
                    if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line)) {
                        plugin.getLogger().warning("Kit '" + kit.id() + "': the console did not recognise the command: " + line);
                    }
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Kit '" + kit.id() + "': command failed: " + line + " (" + e.getMessage() + ")");
                }
            }
        } finally {
            busy.remove(uuid);
        }
        Msg.ok(player, "You received the " + kit.id() + " kit.");
    }

    /** Opens the kit list; a kit that can't be had now says why. */
    public void openMenu(Player player) {
        Dialogs.keep(player);
        UUID uuid = player.getUniqueId();
        Tasks.db(plugin, db, () -> store.claims(uuid), claims -> {
            if (claims == null || !player.isOnline()) return;
            if (kits.all().isEmpty()) {
                Msg.err(player, "There are no kits.");
                return;
            }
            long now = Instant.now().getEpochSecond();
            Dialogs.Screen screen = Dialogs.screen("Kits");
            for (KitManager.Kit kit : kits.all()) {
                String no = refusal(player, kit, claims, now);
                String name = plain(kit.displayName());
                screen.button(no != null ? name + " (" + no + ")" : mustPay(player, kit) ? name + " (" + Money.format(KitSpec.cents(kit.price()), config.currencySymbol()) + ")" : name, contents(kit), no == null ? kit.icon() : Material.BARRIER, p -> openKit(p, kit, name, no));
            }
            screen.open(player);
        });
    }

    /** Why the player can't have the kit now, in a few words, or null. */
    private String refusal(Player player, KitManager.Kit kit, Map<String, Long> claims, long now) {
        if (!mayUse(player, kit)) return "locked";
        if (!rankAllows(player, kit)) return "needs " + plain(rankName(kit));
        long left = KitCooldown.remaining(claims.get(kit.id().toLowerCase(Locale.ROOT)), kit.cooldownSeconds(), now);
        if (!player.hasPermission("cubora.kit.bypass-cooldown")) {
            if (left == KitCooldown.ONCE) return "already claimed";
            if (left > 0) return "in " + Durations.format(left);
        }
        return !config.economyEnabled() && mustPay(player, kit) ? "needs the economy" : null;
    }

    private void openKit(Player viewer, KitManager.Kit kit, String name, String no) {
        Dialogs.Screen screen = Dialogs.screen(name).text(contents(kit).replace("\n", ", "));
        if (no != null) screen.text("Not now: " + no);
        else screen.button(mustPay(viewer, kit) ? "Buy for " + Money.format(KitSpec.cents(kit.price()), config.currencySymbol()) : "Claim", Material.LIME_DYE, p -> {
            MenuManager.close(p);
            claim(p, kit);
        });
        screen.back(this::openMenu).open(viewer);
    }

    private static String contents(KitManager.Kit kit) {
        return String.join("\n", kit.items().stream().map(i -> i.getAmount() + "x " + pretty(i.getType())).toList());
    }

    private static String plain(String text) {
        return text.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }

    private static String pretty(Material m) {
        String lower = m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    // ---- first join

    /** Marks someone new until they were in a world where kits work, for example because they are still in the lobby. */
    private final org.bukkit.NamespacedKey fresh;
    private java.util.function.Predicate<Player> worksHere = p -> true;
    private java.util.function.Predicate<Player> mainWorld = p -> true;

    /**
     * @param worksHere kits are on where the player is, and they have the items of that world
     * @param mainWorld the player is in the server's first game world
     */
    public void places(java.util.function.Predicate<Player> worksHere, java.util.function.Predicate<Player> mainWorld) {
        this.worksHere = worksHere;
        this.mainWorld = mainWorld;
    }

    /** Called when someone may have come to a world with kits. */
    public void arrived(Player player) {
        if (player.getPersistentDataContainer().has(fresh, org.bukkit.persistence.PersistentDataType.BYTE)) welcome(player, "");
    }

    /** Someone is in a world of its own items for the first time. @param world what their items there go by */
    public void begins(Player player, String world) {
        welcome(player, "@" + world);
    }

    @EventHandler
    public void onWorld(org.bukkit.event.player.PlayerChangedWorldEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> arrived(event.getPlayer()), 10L);
    }

    /** Hands out the first-join kits. {@code where} keeps the kits of each world apart, so every one counts once. */
    private void welcome(Player player, String where) {
        UUID uuid = player.getUniqueId();
        if (!player.isOnline() || !config.kitsEnabled() || !worksHere.test(player) || where.isEmpty() && !mainWorld.test(player)) return;
        // Claim history first: a wiped player file must not hand a "once" starter kit out a second time.
        // If the history cannot be read, a brand-new player still gets the starter kit.
        Tasks.db(plugin, db, () -> store.claims(uuid), claims -> {
            if (!player.isOnline() || !config.kitsEnabled() || !worksHere.test(player)) return;
            if (where.isEmpty()) player.getPersistentDataContainer().remove(fresh);
            long now = Instant.now().getEpochSecond();
            for (KitManager.Kit kit : kits.all()) {
                if (!kit.giveOnFirstJoin() || !rankAllows(player, kit)) continue;
                Long last = claims == null ? null : claims.get((kit.id() + where).toLowerCase(Locale.ROOT));
                if (!KitCooldown.ready(last, kit.cooldownSeconds(), now)) continue;
                if (!busy.add(uuid)) continue;
                deliver(player, kit, false, where);
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!config.kitsEnabled() || player.hasPlayedBefore()) return;
        player.getPersistentDataContainer().set(fresh, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> arrived(player), 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        busy.remove(event.getPlayer().getUniqueId());
    }

    /** Admin helper. Blocking: call from the database thread. */
    public Map<String, Long> claimsOf(UUID uuid) {
        return store.claims(uuid);
    }

    /**
     * Admin: lets a player take a kit again ({@code kit} null resets every kit). Returns how many claims were
     * forgotten, 0 when there was nothing to forget. Works for a kit that has since left kits.yml, because the claim
     * row is still there. Blocking: call from the database thread.
     */
    public int resetClaims(UUID uuid, String kit) {
        if (kit == null) return store.resetAll(uuid);
        return store.resetClaim(uuid, kit) ? 1 : 0;
    }
}
