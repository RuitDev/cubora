package com.mcserver.discordbot.game.arena;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.mode.KeptState;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Two islands over nothing and the blocks to get across. In a duel a goal is standing on the other side's patch; alone
 * it is practice against the clock. A fireball duel is played here too: a point for every time the other one falls.
 * Nobody dies: who falls or is beaten starts again on their island. Main thread only.
 */
final class Bridge {

    private static final int Y = 64;
    /** Blocks between the middles of the two islands. */
    private static final int LENGTH = 30;
    private static final int LIMIT_TICKS = 20 * 60 * 10;

    private final Plugin plugin;
    private final PlayerKeeper keeper;
    private final ArenasModule arenas;
    private final World world;
    private final int x;
    private final int z;
    private final boolean practice;
    private final int goals;
    /** The kit of a fireball duel, null when this is about bridging. */
    private final FireKit fire;
    /** The first is red at the low end, the second blue. */
    private final List<UUID> ids = new ArrayList<>();
    private final Set<UUID> inside = new HashSet<>();
    private final int[] score = new int[2];
    private final Set<Block> placed = new HashSet<>();
    private final Consumer<Bridge> done;
    private boolean over;
    private boolean decided;
    private int ticks;
    private long since;
    private int entering;

    Bridge(Plugin plugin, ArenasModule arenas, PlayerKeeper keeper, World world, DuelGround ground, boolean practice, int goals, FireKit fire, List<Player> players, Consumer<Bridge> done) {
        this.fire = fire;
        this.arenas = arenas;
        this.plugin = plugin;
        this.keeper = keeper;
        this.world = world;
        this.x = ground.x() - LENGTH / 2;
        this.z = ground.z();
        this.practice = practice;
        this.goals = goals;
        this.done = done;
        players.forEach(p -> ids.add(p.getUniqueId()));
    }

    List<UUID> players() {
        return ids;
    }

    boolean practice() {
        return practice;
    }

    /** It was played to its end, and nobody left. */
    boolean decided() {
        return decided;
    }

    void begin(List<Player> players) {
        build();
        entering = players.size();
        for (Player p : players) {
            keeper.enter(p, ok -> {
                entering--;
                if (ok && !over) {
                    inside.add(p.getUniqueId());
                    p.setGameMode(GameMode.SURVIVAL);
                    p.setAllowFlight(false);
                    respawn(p);
                    if (fire != null) Msg.info(p, "Knock them off. First to " + goals + " wins. /duels leave ends it.");
                    else Msg.info(p, practice ? "Build across to the gold. /duels leave ends the practice."
                            : "Build across and stand on their colour. First to " + goals + " wins. /duels leave ends it.");
                    since = System.currentTimeMillis();
                } else if (ok) {
                    keeper.leave(p);
                } else if (!over) {
                    end("Somebody's items could not be put aside.");
                }
            });
        }
    }

    private void build() {
        for (int end = 0; end < 2; end++) {
            int cx = x + end * LENGTH;
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int y = Y; y <= Y + 6; y++) world.getBlockAt(cx + dx, y, z + dz).setType(y > Y ? Material.AIR : Math.abs(dx) == 4 || Math.abs(dz) == 3 ? end == 0 ? Material.RED_TERRACOTTA : Material.BLUE_TERRACOTTA : Material.SMOOTH_STONE, false);
                }
            }
            if (fire != null) continue;
            // The patch at the far end of the island, seen from the middle.
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = 2; dx <= 4; dx++) {
                    world.getBlockAt(cx + (end == 0 ? -dx : dx), Y, z + dz).setType(practice ? Material.GOLD_BLOCK : end == 0 ? Material.RED_CONCRETE : Material.BLUE_CONCRETE, false);
                }
            }
        }
    }

    private Location spawn(int end) {
        return new Location(world, x + end * LENGTH + 0.5, Y + 1, z + 0.5, end == 0 ? -90 : 90, 0);
    }

    private int end(Player p) {
        return ids.indexOf(p.getUniqueId());
    }

    void respawn(Player p) {
        int end = end(p);
        keeper.move(p, spawn(end));
        KeptState.clear(p);
        AttributeInstance max = p.getAttribute(ServerCompat.maxHealth());
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(5);
        p.setFireTicks(0);
        outfit(p, fire, practice, end);
        arenas.loadouts().arrange(p, fire == null ? Duels.BRIDGE : fire.id());
    }

    /** Fills an empty inventory. */
    static void outfit(Player p, FireKit fire, boolean practice, int end) {
        Material wool = end == 0 ? Material.RED_WOOL : Material.BLUE_WOOL;
        if (fire != null) {
            fire.give(p);
            p.getInventory().addItem(new ItemStack(Material.SHEARS));
        } else if (!practice) {
            p.getInventory().addItem(new ItemStack(Material.IRON_SWORD), new ItemStack(Material.BOW), new ItemStack(Material.SHEARS),
                    new ItemStack(Material.ARROW, 4), new ItemStack(Material.GOLDEN_APPLE, 3));
        }
        p.getInventory().addItem(new ItemStack(wool, 64), new ItemStack(wool, 64), new ItemStack(wool, 64));
        if (practice) return;
        Material[] pieces = {Material.LEATHER_BOOTS, Material.LEATHER_LEGGINGS, Material.LEATHER_CHESTPLATE, Material.LEATHER_HELMET};
        EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
        for (int i = 0; i < pieces.length; i++) {
            ItemStack item = new ItemStack(pieces[i]);
            item.editMeta(LeatherArmorMeta.class, m -> m.setColor(end == 0 ? Color.RED : Color.BLUE));
            p.getInventory().setItem(slots[i], item);
        }
    }

    void tick() {
        if (over || entering > 0) return;
        ticks++;
        if (fire != null && ticks % 60 == 0) {
            for (Player p : here()) if (!p.getInventory().containsAtLeast(new ItemStack(Material.FIRE_CHARGE), fire.charges)) p.getInventory().addItem(new ItemStack(Material.FIRE_CHARGE));
        }
        for (UUID u : ids) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || !inside.contains(u)) continue;
            Location at = p.getLocation();
            if (at.getWorld() != world || at.getY() < Y - 10 || at.getX() < x - 20 || at.getX() > x + LENGTH + 20 || Math.abs(at.getZ() - z) > 20) {
                if (practice) reset();
                beaten(p);
                if (over) return;
                continue;
            }
            if (fire != null) continue;
            if (!onGoal(at, 1 - end(p))) continue;
            if (practice) {
                Msg.ok(p, "Across in " + Match.seconds(System.currentTimeMillis() - since) + ".");
                reset();
                respawn(p);
            } else {
                score(p);
                return;
            }
        }
        if (ticks < LIMIT_TICKS || practice) return;
        decided = true;
        end(score[0] == score[1] ? "Time is up. A draw." : "Time is up. " + name(score[0] > score[1] ? 0 : 1) + " wins.");
    }

    private boolean onGoal(Location at, int of) {
        double far = (at.getX() - (x + of * LENGTH + 0.5)) * (of == 0 ? -1 : 1);
        return far >= 1.5 && far <= 4.5 && Math.abs(at.getZ() - z - 0.5) <= 1.5 && at.getY() >= Y + 0.9 && at.getY() < Y + 1.2;
    }

    private void reset() {
        for (Block b : placed) b.setType(Material.AIR, false);
        placed.clear();
        since = System.currentTimeMillis();
    }

    private String name(int end) {
        String n = Bukkit.getOfflinePlayer(ids.get(end)).getName();
        return n == null ? "?" : n;
    }

    /** Fell or out of health: in a fireball duel a point for the other one. */
    void beaten(Player p) {
        Player other = fire == null ? null : Bukkit.getPlayer(ids.get(1 - end(p)));
        if (other == null) respawn(p);
        else score(other);
    }

    /** True in a fireball duel. */
    boolean blasting() {
        return fire != null;
    }

    private void score(Player by) {
        int end = end(by);
        score[end]++;
        String line = by.getName() + " scored. " + score[0] + " : " + score[1];
        for (Player p : here()) {
            Msg.info(p, line);
            p.sendActionBar(LegacyComponentSerializer.legacySection().deserialize("§c" + score[0] + " §7: §9" + score[1]));
        }
        decided = score[end] >= goals;
        if (decided) end(by.getName() + " wins " + score[end] + " : " + score[1 - end] + ".");
        else for (Player p : here()) respawn(p);
    }

    /** True where this player may put a block or take one of theirs away. */
    boolean buildable(Block b) {
        if (over || b.getWorld() != world || b.getX() < x - 4 || b.getX() > x + LENGTH + 4 || b.getY() < Y || b.getY() > Y + 6 || Math.abs(b.getZ() - z) > 6) return false;
        // Not on the spots where players appear.
        return !(b.getY() > Y && b.getZ() == z && (b.getX() == x || b.getX() == x + LENGTH));
    }

    /** Throws the fire charge in their hand. */
    void shoot(Player p) {
        if (over || fire == null || entering > 0 || p.hasCooldown(Material.FIRE_CHARGE)) return;
        ItemStack held = p.getInventory().getItemInMainHand();
        held.setAmount(held.getAmount() - 1);
        p.setCooldown(Material.FIRE_CHARGE, 10);
        Fireball ball = p.launchProjectile(Fireball.class);
        ball.setDirection(p.getLocation().getDirection());
        ball.setYield(2);
        ball.setIsIncendiary(false);
    }

    /** Lights a block of TNT from their hand instead of placing it. */
    void light(Player p, Block at) {
        ItemStack held = p.getInventory().getItemInMainHand();
        if (held.getType() == Material.TNT) held.setAmount(held.getAmount() - 1);
        world.spawn(at.getLocation().add(0.5, 0, 0.5), TNTPrimed.class, tnt -> {
            tnt.setFuseTicks(40);
            tnt.setSource(p);
        });
    }

    /** Throws everyone near a blast away from it, the one who caused it too, so they can leap with it. */
    void blast(Location from) {
        List<Player> near = here();
        // A tick later, over the game's own push.
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player p : near) {
                if (over || !p.isOnline() || p.getWorld() != from.getWorld()) continue;
                Vector away = p.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
                double far = away.length();
                if (far >= 5 || far < 0.01) continue;
                double power = 1.6 * (1 - far / 6);
                p.setVelocity(away.normalize().multiply(power).setY(Math.max(0.5, power * 0.8)));
            }
        });
    }

    void placed(Block b) {
        placed.add(b);
    }

    boolean breakable(Block b) {
        return placed.contains(b);
    }

    private List<Player> here() {
        List<Player> out = new ArrayList<>();
        for (UUID u : ids) if (inside.contains(u) && Bukkit.getPlayer(u) != null) out.add(Bukkit.getPlayer(u));
        return out;
    }

    /** The player is disconnecting: the keeper gives their things back by itself. */
    void quit(Player p) {
        inside.remove(p.getUniqueId());
        end(p.getName() + " left.");
    }

    void end(String why) {
        if (over) return;
        over = true;
        for (Player p : here()) {
            Msg.info(p, why);
            keeper.leave(p);
        }
        inside.clear();
        reset();
        BoundingBox box = new BoundingBox(x - 20, Y - 20, z - 20, x + LENGTH + 20, Y + 20, z + 20);
        if (plugin.isEnabled()) world.getNearbyEntities(box, e -> e instanceof Item || e instanceof Projectile || e instanceof TNTPrimed).forEach(org.bukkit.entity.Entity::remove);
        done.accept(this);
    }
}
