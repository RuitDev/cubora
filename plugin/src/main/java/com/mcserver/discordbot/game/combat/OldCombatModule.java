package com.mcserver.discordbot.game.combat;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.settings.SettingsService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Egg;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The {@code oldcombat} module: fighting as in Minecraft 1.8. No waiting between hits, the old knockback and damage,
 * blocking with a sword, slow healing, the old golden apple, and no second hand. It can be on in one world and off in
 * another, and a match can ask for it for its players alone ({@link #forMatches}). The faster arm is never written to
 * the player's file. The half second in which a player can't be hurt again is the same as then and stays. Main thread only.
 */
public final class OldCombatModule implements Listener {

    private static final NamespacedKey KEY = new NamespacedKey("cubora", "oldcombat");
    private static final UUID ID = UUID.nameUUIDFromBytes("cubora:oldcombat".getBytes(StandardCharsets.UTF_8));
    /** Minecraft allows 1024 at most, and 4 is usual. */
    private static final double FASTER = 1000;
    /** A held right button is sent every 4 ticks, so a sword counts as raised this long after the last one. */
    private static final int BLOCK_TICKS = 6;
    /** Ticks between two points of health from a full stomach. */
    private static final int HEAL_TICKS = 80;

    private final Plugin plugin;
    private final SettingsService settings;
    private final Predicate<Player> active;
    /** Who this object has changed, so that only those are put back. */
    private final Set<UUID> armed = new HashSet<>();
    private final Map<UUID, Integer> raised = new HashMap<>();
    private final Map<UUID, Vector> pushes = new HashMap<>();
    private BukkitTask clock;
    private int seconds;

    /** @param off whether this module is off in the world with this name */
    public OldCombatModule(Plugin plugin, SettingsService settings, Predicate<String> off) {
        this(plugin, settings, p -> CombatStyle.of(p.getUniqueId()) == null && !off.test(p.getWorld().getName()), null);
    }

    private OldCombatModule(Plugin plugin, SettingsService settings, Predicate<Player> active, Void marker) {
        this.plugin = plugin;
        this.settings = settings;
        this.active = active;
    }

    /** For players a match gives 1.8 fighting with {@link CombatStyle}, whether or not the module is on. */
    public static OldCombatModule forMatches(Plugin plugin, SettingsService settings) {
        return new OldCombatModule(plugin, settings, p -> Boolean.TRUE.equals(CombatStyle.of(p.getUniqueId())), null);
    }

    public void start() {
        clock = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            seconds++;
            Bukkit.getOnlinePlayers().forEach(p -> {
                arm(p);
                if (seconds % (HEAL_TICKS / 20) == 0) heal(p);
            });
        }, 1, 20);
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        Bukkit.getOnlinePlayers().forEach(this::usual);
        raised.clear();
        pushes.clear();
    }

    private boolean on(Player p, String part) {
        return active.test(p) && settings.getBoolean("oldcombat." + part);
    }

    private static AttributeInstance speed(Player p) {
        Attribute speed = ServerCompat.attribute("attack_speed");
        return speed == null ? null : p.getAttribute(speed);
    }

    /** Also again and again: a player who respawns has a new body, and a world can be switched at any time. */
    private void arm(Player p) {
        arm(p, p.getInventory().getItemInMainHand());
    }

    private void arm(Player p, ItemStack held) {
        if (!active.test(p)) {
            usual(p);
            return;
        }
        armed.add(p.getUniqueId());
        if (settings.getBoolean("oldcombat.no-offhand")) emptyOffhand(p);
        AttributeInstance speed = speed(p);
        if (speed == null) return;
        if (OldCombatRules.keepsPace(held == null ? "" : held.getType().name())) {
            ServerCompat.removeModifier(speed, KEY);
            return;
        }
        if (speed.getValue() >= FASTER) return;
        ServerCompat.removeModifier(speed, KEY);
        speed.addTransientModifier(ServerCompat.addition(KEY, ID, FASTER));
    }

    private void usual(Player p) {
        if (!armed.remove(p.getUniqueId())) return;
        AttributeInstance speed = speed(p);
        if (speed != null) ServerCompat.removeModifier(speed, KEY);
        p.setCooldown(Material.SHIELD, 0);
    }

    /** Shields stay down, and what is in the second hand goes into the inventory when there is room. */
    private static void emptyOffhand(Player p) {
        p.setCooldown(Material.SHIELD, 40);
        if (p.getGameMode() == GameMode.CREATIVE) return;
        ItemStack held = p.getInventory().getItemInOffHand();
        if (held.getType().isAir() || p.getInventory().firstEmpty() < 0) return;
        p.getInventory().setItemInOffHand(null);
        p.getInventory().addItem(held);
    }

    private void heal(Player p) {
        if (!on(p, "regen") || p.isDead() || p.getFoodLevel() < 18) return;
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return;
        if (!Boolean.TRUE.equals(p.getWorld().getGameRuleValue(GameRule.NATURAL_REGENERATION))) return;
        AttributeInstance max = p.getAttribute(ServerCompat.maxHealth());
        double most = max == null ? 20 : max.getValue();
        if (p.getHealth() >= most) return;
        p.setHealth(Math.min(most, p.getHealth() + 1));
        p.setExhaustion(p.getExhaustion() + 3);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        arm(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        arm(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHold(PlayerItemHeldEvent e) {
        if (active.test(e.getPlayer())) arm(e.getPlayer(), e.getPlayer().getInventory().getItem(e.getNewSlot()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        usual(e.getPlayer());
        raised.remove(e.getPlayer().getUniqueId());
        pushes.remove(e.getPlayer().getUniqueId());
    }

    /** Before others look at the damage. */
    @EventHandler(priority = EventPriority.LOW)
    public void onHit(EntityDamageByEntityEvent e) {
        Entity by = e.getDamager();
        // Without any damage a snowball or an egg would not push a player.
        if ((by instanceof Snowball || by instanceof Egg) && e.getEntity() instanceof Player v && e.getDamage() <= 0 && on(v, "projectile-knockback")) e.setDamage(0.0001);
        if (by instanceof Player p && active.test(p)) {
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) {
                if (!settings.getBoolean("oldcombat.sweeping")) e.setCancelled(true);
                return;
            }
            if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                ItemStack weapon = p.getInventory().getItemInMainHand();
                if (settings.getBoolean("oldcombat.damage")) {
                    Enchantment sharpness = Enchantment.getByKey(NamespacedKey.minecraft("sharpness"));
                    int level = sharpness == null ? 0 : weapon.getEnchantmentLevel(sharpness);
                    e.setDamage(e.getDamage() * OldCombatRules.times(weapon.getType().name()) + OldCombatRules.sharpness(level));
                }
                // Today a sprinting player never gets a critical hit; then they did.
                if (p.isSprinting() && settings.getBoolean("oldcombat.crits") && falling(p) && !OldCombatRules.keepsPace(weapon.getType().name())) e.setDamage(e.getDamage() * 1.5);
            }
        }
        if (e.getEntity() instanceof Player victim && on(victim, "sword-blocking") && blocking(victim)) e.setDamage(OldCombatRules.blocked(e.getDamage()));
    }

    private static boolean falling(Player p) {
        return p.getFallDistance() > 0 && !((Entity) p).isOnGround() && !p.isClimbing() && !p.isInWater() && !p.isInsideVehicle()
                && !p.hasPotionEffect(PotionEffectType.BLINDNESS);
    }

    private boolean blocking(Player p) {
        Integer at = raised.get(p.getUniqueId());
        return at != null && Bukkit.getCurrentTick() - at <= BLOCK_TICKS && p.getInventory().getItemInMainHand().getType().name().endsWith("_SWORD");
    }

    /** After everyone had their say about the hit: the old knockback replaces the server's when it sends it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKnock(EntityDamageByEntityEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof Player v)) return;
        if (!on(p, "knockback") || OldCombatRules.keepsPace(p.getInventory().getItemInMainHand().getType().name()) || v.getNoDamageTicks() > v.getMaximumNoDamageTicks() / 2) return;
        Enchantment knockback = Enchantment.getByKey(NamespacedKey.minecraft("knockback"));
        int extra = (knockback == null ? 0 : p.getInventory().getItemInMainHand().getEnchantmentLevel(knockback)) + (p.isSprinting() ? 1 : 0);
        Attribute resist = ServerCompat.attribute("knockback_resistance");
        AttributeInstance resistance = resist == null ? null : v.getAttribute(resist);
        Vector was = v.getVelocity();
        double[] to = OldCombatRules.knockback(was.getX(), was.getY(), was.getZ(), p.getLocation().getX() - v.getLocation().getX(),
                p.getLocation().getZ() - v.getLocation().getZ(), extra, p.getLocation().getYaw(), resistance == null ? 0 : resistance.getValue());
        UUID u = v.getUniqueId();
        Vector push = new Vector(to[0], to[1], to[2]);
        pushes.put(u, push);
        Bukkit.getScheduler().runTask(plugin, () -> pushes.remove(u, push));
    }

    @EventHandler
    public void onVelocity(PlayerVelocityEvent e) {
        Vector push = pushes.remove(e.getPlayer().getUniqueId());
        if (push != null) e.setVelocity(push);
    }

    /** A fishing hook pushes whoever it hits, as it did. */
    @EventHandler
    public void onHook(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof FishHook hook) || !(e.getHitEntity() instanceof Player v) || !(hook.getShooter() instanceof Player p)) return;
        if (p == v || v.getGameMode() == GameMode.CREATIVE || !on(v, "projectile-knockback") || v.getNoDamageTicks() > v.getMaximumNoDamageTicks() / 2) return;
        v.damage(0.0001, hook);
    }

    // ---- blocking

    private void raise(Player p) {
        if (on(p, "sword-blocking") && p.getInventory().getItemInMainHand().getType().name().endsWith("_SWORD")) raised.put(p.getUniqueId(), Bukkit.getCurrentTick());
    }

    /** Right clicks on air arrive as cancelled, so cancelled ones count too. */
    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() == EquipmentSlot.HAND && (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK)) raise(e.getPlayer());
    }

    @EventHandler
    public void onUseEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() == EquipmentSlot.HAND) raise(e.getPlayer());
    }

    // ---- healing and golden apples

    @EventHandler(ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent e) {
        if (e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED && e.getEntity() instanceof Player p && on(p, "regen")) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        if (e.getItem().getType() != Material.ENCHANTED_GOLDEN_APPLE || !on(p, "golden-apples")) return;
        // A tick later, over what today's apple has just given.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || p.isDead()) return;
            effect(p, "absorption", 120, 0);
            effect(p, "regeneration", 30, 4);
            effect(p, "resistance", 300, 0);
            effect(p, "fire_resistance", 300, 0);
        });
    }

    private static void effect(Player p, String key, int seconds, int amplifier) {
        PotionEffectType type = PotionEffectType.getByKey(NamespacedKey.minecraft(key));
        if (type == null) return;
        p.removePotionEffect(type);
        p.addPotionEffect(new PotionEffect(type, seconds * 20, amplifier));
    }

    // ---- no second hand

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (on(e.getPlayer(), "no-offhand") && e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !on(p, "no-offhand") || p.getGameMode() == GameMode.CREATIVE) return;
        boolean slot = e.getClickedInventory() == p.getInventory() && e.getSlot() == 40 && !e.getCursor().getType().isAir();
        if (slot || e.getClick() == ClickType.SWAP_OFFHAND) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        // Slot 45 of the player's own screen is the second hand.
        if (e.getView().getTopInventory().getType() == InventoryType.CRAFTING && e.getRawSlots().contains(45)
                && e.getWhoClicked() instanceof Player p && on(p, "no-offhand") && p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }
}
