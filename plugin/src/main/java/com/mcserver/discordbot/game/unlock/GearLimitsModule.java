package com.mcserver.discordbot.game.unlock;

import com.mcserver.discordbot.game.unlock.GearLimits.Enchant;
import com.mcserver.discordbot.game.unlock.GearLimits.Tier;
import com.mcserver.discordbot.game.util.Msg;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The {@code gearlimits} module: the best armour and tools of a server, and the strongest enchantments. Gear above the
 * limit can't be crafted, worn or used, but is never taken away; an enchantment above it goes down to the limit once
 * the item is made, worn or held. Main thread only.
 */
public final class GearLimitsModule implements Listener {

    private static final String ID = "gearlimits";

    private final Plugin plugin;
    private final SettingsService settings;
    private final Predicate<String> off;
    private final Predicate<Player> exempt;
    private final GearGuard guard;
    private BukkitTask clock;

    /** @param off whether this feature is off in a world @param exempt who is in a match */
    public GearLimitsModule(Plugin plugin, SettingsService settings, Predicate<String> off, Predicate<Player> exempt) {
        this.plugin = plugin;
        this.settings = settings;
        this.off = off;
        this.exempt = exempt;
        this.guard = new GearGuard(this::why);
    }

    public List<Listener> listeners() {
        return List.of(this, guard);
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, this::look, 20, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        guard.clear();
    }

    private boolean free(Player p) {
        return GearGuard.free(p) || exempt.test(p) || off.test(p.getWorld().getName()) || p.hasPermission("cubora." + ID + ".bypass");
    }

    private Tier most(String what) {
        return Tier.find(settings.get(ID + "." + what));
    }

    private String why(Player p, ItemStack item) {
        String broken = GearLimits.broken(item.getType().name(), most("armor"), most("tools"));
        if (broken == null || free(p)) return null;
        return broken.equals("armor") ? "The best armor on this server is " + most("armor").label() + "." : "The best tools and weapons on this server are " + most("tools").label() + ".";
    }

    private int allowed(Enchantment enchantment, int level) {
        Enchant known = GearLimits.find(enchantment.getKey().getKey());
        return known == null ? level : GearLimits.allowed(known, level, settings.getInt(known.key()));
    }

    /** Lowers what is too strong. Books keep their text; what they put on an item is lowered there. */
    private boolean lower(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        boolean changed = false;
        for (Map.Entry<Enchantment, Integer> one : Map.copyOf(item.getEnchantments()).entrySet()) {
            int allowed = allowed(one.getKey(), one.getValue());
            if (allowed == one.getValue()) continue;
            item.removeEnchantment(one.getKey());
            if (allowed > 0) item.addUnsafeEnchantment(one.getKey(), allowed);
            changed = true;
        }
        return changed;
    }

    /** What the table shows before the click. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOffer(PrepareItemEnchantEvent e) {
        if (free(e.getEnchanter())) return;
        for (EnchantmentOffer offer : e.getOffers()) {
            if (offer == null) continue;
            int allowed = allowed(offer.getEnchantment(), offer.getEnchantmentLevel());
            if (allowed > 0) offer.setEnchantmentLevel(allowed);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        if (free(e.getEnchanter())) return;
        Map<Enchantment, Integer> added = e.getEnchantsToAdd();
        added.replaceAll(this::allowed);
        added.values().removeIf(level -> level < 1);
        if (!added.isEmpty()) return;
        e.setCancelled(true); // nothing would be left of it, so it costs nothing either
        Msg.err(e.getEnchanter(), "That enchantment is off on this server. Try another one.");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvil(PrepareAnvilEvent e) {
        if (!(e.getView().getPlayer() instanceof Player p) || free(p) || e.getResult() == null) return;
        ItemStack result = e.getResult().clone();
        if (lower(result)) e.setResult(result);
    }

    /** Found, traded and older gear. */
    private void look() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || free(p)) continue;
            guard.undress(p);
            PlayerInventory bags = p.getInventory();
            boolean changed = false;
            ItemStack[] worn = bags.getArmorContents();
            for (ItemStack one : worn) changed |= lower(one);
            if (changed) bags.setArmorContents(worn);
            ItemStack main = bags.getItemInMainHand();
            if (lower(main)) {
                bags.setItemInMainHand(main);
                changed = true;
            }
            ItemStack second = bags.getItemInOffHand();
            if (lower(second)) {
                bags.setItemInOffHand(second);
                changed = true;
            }
            if (changed) Msg.info(p, "An enchantment was stronger than this server allows, so it went down to the limit.");
        }
    }
}
