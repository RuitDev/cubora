package com.mcserver.discordbot.game.troll;

import com.mcserver.discordbot.compat.ServerCompat;
import com.mcserver.discordbot.game.gui.Dialogs;
import com.mcserver.discordbot.game.util.Msg;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The pranks themselves. Blocks that seem to change only change on the screen of whoever is pranked. Creatures and
 * falling things carry {@link #TAG}, can't be hurt or used, drop nothing and are not saved. Main thread only.
 */
final class Pranks implements Listener {

    private static final String TAG = "cubora_troll";
    private static final int TICKS = 20;
    private static final int CHICKENS = 16;
    private static final int TNT = 12;
    private static final int ANVILS = 5;
    private static final int DIAMONDS = 60;
    private static final double GIANT = 4;
    private static final double TINY = 0.12;
    /** The two names Minecraft itself has jokes for. */
    private static final String ON_ITS_HEAD = "Dinnerbone";
    private static final String RAINBOW = "jeb_";
    private static final List<String> LINES = List.of(
            "I have something to confess: I am three chickens in a coat.",
            "Does anyone know how to craft a table? Asking for a friend.",
            "I just hugged a creeper. It was worth it.",
            "Please don't look into my chests. It is all dirt.",
            "I am the prettiest villager here. Hmm.",
            "I ran away from a baby zombie again.",
            "Guys, I think I left the oven on in the Nether.",
            "I still sleep with the lights on. Because of phantoms.",
            "Everyone who reads this owes me a diamond.",
            "Oink.");

    private final Plugin plugin;
    private final Acts acts;
    private final Random random = new Random();
    private final NamespacedKey turned = new NamespacedKey("cubora", "troll_turned");
    private final NamespacedKey sized = new NamespacedKey("cubora", "troll_size");
    private final UUID sizedId = UUID.fromString("c0b0fa5e-50d5-4c0b-8a5e-5011d5c0b0fc");
    /** Everybody hears them crouch. */
    private final Set<UUID> farting = new HashSet<>();
    /** Whom a prank sends flying or squashes: nothing of it hurts until then. */
    private final Map<UUID, Long> unhurt = new HashMap<>();
    private final Set<Entity> props = new HashSet<>();

    Pranks(Plugin plugin, Acts acts) {
        this.plugin = plugin;
        this.acts = acts;
    }

    void stop() {
        for (Entity e : List.copyOf(props)) remove(e);
        farting.clear();
        unhurt.clear();
    }

    /** Null when it began, or why it can't. */
    String play(Player p, Prank prank) {
        switch (prank) {
            case CREEPER -> creeper(p);
            case STARE -> stare(p);
            case GUARDIAN -> p.showElderGuardian();
            case DOORS -> doors(p);
            case BAN -> kick(p);
            case SHEEP -> sheep(p);
            case SWAP -> {
                return swap(p);
            }
            case FART -> fart(p);
            case SAY -> p.chat(LINES.get(random.nextInt(LINES.size())));
            case GIANT -> {
                return size(p, GIANT, 20);
            }
            case TINY -> {
                return size(p, TINY, 30);
            }
            case UPSIDEDOWN -> {
                return upsideDown(p);
            }
            case DRUNK -> drunk(p);
            case CREDITS -> p.showWinScreen();
            case DEMO -> p.showDemoScreen();
            case CHICKENS -> chickens(p);
            case ANVIL -> anvils(p);
            case ROCKET -> {
                return rocket(p);
            }
            case TNT -> tnt(p);
            case HOLE -> hole(p);
            case JAIL -> jail(p);
            case DIAMONDS -> diamonds(p);
            default -> throw new IllegalArgumentException(prank.name());
        }
        return null;
    }

    // ---- scary

    /** A real creeper with a real chase. Only the end is not real. */
    private void creeper(Player p) {
        Location at = spot(p, 5, 9, back(p));
        Creeper creeper = prop(p.getWorld(), at == null ? behind(p, 2) : at, Creeper.class, c -> {
            c.setMaxFuseTicks(Short.MAX_VALUE);
            c.setExplosionRadius(0);
        });
        p.playSound(creeper.getLocation(), "entity.creeper.primed", SoundCategory.MASTER, 1f, 1f);
        acts.run(p, 10, 18, i -> {
            if (!creeper.isValid()) return;
            creeper.setTarget(p);
            creeper.getPathfinder().moveTo(p, 1.4);
            if (i % 3 == 0) p.playSound(creeper.getLocation(), "entity.creeper.primed", SoundCategory.MASTER, 1f, 1f);
        }, () -> {
            if (creeper.isValid()) confetti(creeper.getLocation());
            remove(creeper);
        });
    }

    /** Stands somewhere behind them. Looked at for a moment, it is gone, and soon stands somewhere else. */
    private void stare(Player p) {
        ArmorStand[] figure = {null};
        int[] seen = {0};
        acts.run(p, 2, 40 * TICKS / 2, i -> {
            if (figure[0] == null || !figure[0].isValid()) {
                if (i % 20 != 0) return;
                Location at = spot(p, 7, 14, back(p));
                if (at == null) return;
                figure[0] = prop(p.getWorld(), at, ArmorStand.class, a -> {
                    a.setVisibleByDefault(false);
                    a.setBasePlate(false);
                    a.setArms(true);
                    a.setDisabledSlots(org.bukkit.inventory.EquipmentSlot.values());
                    a.getEquipment().setHelmet(face(p));
                    a.getEquipment().setChestplate(black(Material.LEATHER_CHESTPLATE));
                    a.getEquipment().setLeggings(black(Material.LEATHER_LEGGINGS));
                    a.getEquipment().setBoots(black(Material.LEATHER_BOOTS));
                });
                p.showEntity(plugin, figure[0]);
                p.playSound(at, "entity.enderman.stare", SoundCategory.MASTER, 1.5f, 0.6f);
                seen[0] = 0;
                return;
            }
            Location at = figure[0].getLocation();
            at.setDirection(p.getEyeLocation().subtract(at.clone().add(0, 1.6, 0)).toVector());
            figure[0].teleport(at);
            Vector there = at.toVector().add(new Vector(0, 1.6, 0)).subtract(p.getEyeLocation().toVector());
            boolean looking = there.lengthSquared() > 0.01 && there.clone().normalize().dot(p.getEyeLocation().getDirection()) > 0.9;
            if (looking) seen[0]++;
            if (seen[0] > 6 || there.length() > 24 || there.length() < 3) {
                p.playSound(at, "entity.enderman.teleport", SoundCategory.MASTER, 1f, 0.6f);
                remove(figure[0]);
                figure[0] = null;
            }
        }, () -> remove(figure[0]));
    }

    private void doors(Player p) {
        List<Block> doors = new ArrayList<>();
        Block middle = p.getLocation().getBlock();
        for (int x = -10; x <= 10; x++) for (int y = -4; y <= 4; y++) for (int z = -10; z <= 10; z++) {
            Block b = middle.getRelative(x, y, z);
            if (doors.size() < 60 && Tag.DOORS.isTagged(b.getType()) || Tag.TRAPDOORS.isTagged(b.getType()) || Tag.FENCE_GATES.isTagged(b.getType())) doors.add(b);
        }
        acts.run(p, 6, 16, i -> {
            for (Block b : doors) {
                if (!(b.getBlockData() instanceof Openable open)) continue; // broken meanwhile
                open.setOpen(open.isOpen() ^ i % 2 == 0);
                p.sendBlockChange(b.getLocation(), open);
            }
            Location from = doors.isEmpty() ? behind(p, 2) : doors.get(random.nextInt(doors.size())).getLocation();
            if (doors.isEmpty() && i % 3 == 0) p.playSound(from, "entity.zombie.attack_wooden_door", SoundCategory.MASTER, 0.6f, 0.7f); // no door: somebody knocks
            else if (!doors.isEmpty()) p.playSound(from, i % 2 == 0 ? "block.wooden_door.open" : "block.wooden_door.close", SoundCategory.MASTER, 1f, 0.8f);
        }, () -> real(p, doors));
    }

    private void kick(Player p) {
        p.playSound(p.getLocation(), "entity.wither.spawn", SoundCategory.MASTER, 0.6f, 1f);
        for (Player other : Bukkit.getOnlinePlayers()) if (other != p) Msg.info(other, p.getName() + " was kicked: too good at this game.");
        Dialogs.screen("Connection lost").text("You were kicked by an operator.").text("Reason: too good at this game").closeLabel("Back to the server list").open(p);
        acts.run(p, 6 * TICKS, 2, i -> { }, () -> {
            if (!p.isOnline()) return;
            Dialogs.close(p);
            p.showTitle(Title.title(Component.text("§a" + Msg.tr(p, "Just kidding!")), Component.text("§7" + Msg.tr(p, "Nobody kicked you."))));
        });
    }

    // ---- silly

    private void sheep(Player p) {
        Location at = spot(p, 2, 5, any());
        Sheep sheep = prop(p.getWorld(), at == null ? p.getLocation() : at, Sheep.class, s -> {
            s.customName(Component.text(RAINBOW));
            s.setCustomNameVisible(false);
        });
        acts.run(p, 10, 90, i -> {
            if (!sheep.isValid()) return;
            if (sheep.getWorld() != p.getWorld() || sheep.getLocation().distanceSquared(p.getLocation()) > 14 * 14) {
                Location near = spot(p, 2, 6, any());
                if (near != null) sheep.teleport(near);
            }
            sheep.getPathfinder().moveTo(p, 1.5);
            if (i % 5 == 0) p.getWorld().playSound(sheep.getLocation(), "entity.sheep.ambient", SoundCategory.NEUTRAL, 1f, 0.7f + random.nextFloat() * 0.8f);
        }, () -> remove(sheep));
    }

    private String swap(Player p) {
        if (!standing(p)) return "They have to stand on the ground.";
        Location to = spot(p, 5, 10, any());
        if (to == null) return "There is no room for that here.";
        Location from = p.getLocation();
        to.setYaw(from.getYaw());
        to.setPitch(from.getPitch());
        if (!p.teleport(to)) return "Not right now.";
        Chicken chicken = prop(p.getWorld(), from, Chicken.class, c -> {
            c.customName(Component.text(p.getName()));
            c.setCustomNameVisible(true);
        });
        p.getWorld().spawnParticle(Particle.CLOUD, from.clone().add(0, 0.5, 0), 30, 0.4, 0.4, 0.4, 0.05);
        p.getWorld().playSound(from, "entity.chicken.ambient", SoundCategory.NEUTRAL, 1f, 1f);
        p.playSound(to, "entity.enderman.teleport", SoundCategory.MASTER, 1f, 1.6f);
        acts.run(p, 2 * TICKS, 6, i -> p.getWorld().playSound(chicken.getLocation(), "entity.chicken.ambient", SoundCategory.NEUTRAL, 1f, 1f), () -> remove(chicken));
        return null;
    }

    private void fart(Player p) {
        acts.run(p, TICKS, 60, i -> farting.add(p.getUniqueId()), () -> farting.remove(p.getUniqueId()));
        toot(p);
    }

    private void toot(Player p) {
        Location from = p.getLocation().add(0, 0.6, 0).subtract(p.getLocation().getDirection().setY(0).multiply(0.4));
        p.getWorld().playSound(from, "entity.player.burp", SoundCategory.PLAYERS, 1.4f, 0.5f + random.nextFloat() * 0.25f);
        p.getWorld().spawnParticle(Particle.CLOUD, from, 8, 0.15, 0.1, 0.15, 0.03);
    }

    private String size(Player p, double times, int seconds) {
        AttributeInstance scale = scale(p);
        if (scale == null) return "That needs Minecraft 1.20.5 or newer.";
        safe(p, seconds + 5);
        acts.run(p, TICKS, seconds, i -> {
            if (i > 0) return;
            scale.addTransientModifier(ServerCompat.modifier(sized, sizedId, times - 1, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
            p.getWorld().playSound(p.getLocation(), "entity.puffer_fish.blow_up", SoundCategory.PLAYERS, 1f, times > 1 ? 0.5f : 1.8f);
        }, () -> {
            ServerCompat.removeModifier(scale, sized);
            p.getWorld().playSound(p.getLocation(), "entity.puffer_fish.blow_out", SoundCategory.PLAYERS, 1f, 1f);
        });
        return null;
    }

    private static AttributeInstance scale(Player p) {
        Attribute scale = ServerCompat.attribute("scale");
        return scale == null ? null : p.getAttribute(scale);
    }

    private String upsideDown(Player p) {
        List<LivingEntity> all = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(24, 12, 24)) {
            if (e instanceof Mob m && m.customName() == null && !m.getScoreboardTags().contains(TAG)) all.add(m);
        }
        if (all.isEmpty()) return "There is no creature near them.";
        for (LivingEntity e : all) {
            e.getPersistentDataContainer().set(turned, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            e.customName(Component.text(ON_ITS_HEAD));
            e.setCustomNameVisible(false);
        }
        p.playSound(p.getLocation(), "entity.illusioner.mirror_move", SoundCategory.MASTER, 1f, 1f);
        acts.run(p, TICKS, 40, i -> { }, () -> all.forEach(this::backOnItsFeet));
        return null;
    }

    private void backOnItsFeet(Entity e) {
        if (!e.getPersistentDataContainer().has(turned, org.bukkit.persistence.PersistentDataType.BYTE)) return;
        e.getPersistentDataContainer().remove(turned);
        e.customName(null);
    }

    /** Creatures that were unloaded, or saved by a crash, while they stood on their heads. */
    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity each : e.getEntities()) backOnItsFeet(each);
    }

    private void drunk(Player p) {
        PotionEffectType nausea = Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft("nausea"));
        boolean mine = nausea != null && !p.hasPotionEffect(nausea);
        if (mine) p.addPotionEffect(new PotionEffect(nausea, 15 * TICKS, 0, false, false, false));
        p.playSound(p.getLocation(), "entity.player.burp", SoundCategory.MASTER, 1f, 0.8f);
        acts.run(p, 4, 15 * TICKS / 4, i -> {
            Location at = p.getLocation();
            Vector side = new Vector(-Math.cos(Math.toRadians(at.getYaw())), 0, -Math.sin(Math.toRadians(at.getYaw())));
            if (standing(p) && i % 3 == 0) p.setVelocity(p.getVelocity().add(side.multiply(Math.sin(i / 4.0) * 0.18)));
            if (i % 20 == 19) p.playSound(at, "entity.player.burp", SoundCategory.MASTER, 1f, 0.7f + random.nextFloat() * 0.4f);
        }, () -> {
            if (mine) p.removePotionEffect(nausea);
        });
    }

    /** Baby chickens drop nothing, can't be hurt and are gone after a few seconds. */
    private void chickens(Player p) {
        List<Entity> mine = new ArrayList<>();
        for (int i = 0; i < CHICKENS; i++) {
            Location at = p.getLocation().add(random.nextDouble() * 6 - 3, 4 + random.nextDouble() * 4, random.nextDouble() * 6 - 3);
            if (at.getBlock().isPassable()) mine.add(prop(p.getWorld(), at, Chicken.class, c -> {
                c.setBaby();
                c.setAgeLock(true);
            }));
        }
        p.playSound(p.getLocation(), "entity.chicken.ambient", SoundCategory.MASTER, 1f, 1f);
        acts.run(p, 10 * TICKS, 2, i -> { }, () -> mine.forEach(this::remove));
    }

    // ---- chaos

    private void anvils(Player p) {
        safe(p, 12);
        AttributeInstance scale = scale(p);
        List<Entity> mine = new ArrayList<>();
        boolean[] flat = {false};
        acts.run(p, 12, ANVILS + 8, i -> {
            if (i >= ANVILS) return;
            Location at = p.getLocation().add(0, room(p, 14), 0);
            FallingBlock anvil = p.getWorld().spawnFallingBlock(at, Material.ANVIL.createBlockData());
            anvil.setDropItem(false);
            anvil.setCancelDrop(true);
            anvil.setHurtEntities(false);
            mine.add(mark(anvil));
            p.playSound(at, "entity.arrow.shoot", SoundCategory.MASTER, 1f, 0.5f);
            Bukkit.getScheduler().runTaskTimer(plugin, task -> {
                if (!anvil.isValid() || !p.isOnline()) {
                    remove(anvil);
                    task.cancel();
                } else if (anvil.getWorld() == p.getWorld() && anvil.getLocation().distanceSquared(p.getEyeLocation()) < 2.2) {
                    clang(anvil.getLocation());
                    remove(anvil);
                    task.cancel();
                    if (scale != null && !flat[0]) {
                        flat[0] = true;
                        scale.addTransientModifier(ServerCompat.modifier(sized, sizedId, -0.6, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
                    }
                }
            }, 1, 1);
        }, () -> {
            mine.forEach(this::remove);
            if (scale == null || !flat[0]) return;
            ServerCompat.removeModifier(scale, sized);
            p.getWorld().playSound(p.getLocation(), "entity.slime.squish", SoundCategory.PLAYERS, 1f, 1.4f);
        });
    }

    private void clang(Location at) {
        at.getWorld().playSound(at, "block.anvil.land", SoundCategory.BLOCKS, 1f, 0.9f + random.nextFloat() * 0.3f);
        at.getWorld().spawnParticle(Particle.CLOUD, at, 15, 0.3, 0.2, 0.3, 0.05);
    }

    private String rocket(Player p) {
        if (!standing(p) || room(p, 14) < 14) return "They have to stand on the ground, under the open sky.";
        safe(p, 40);
        PotionEffectType slow = Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft("slow_falling"));
        p.setVelocity(new Vector(0, 2.6, 0));
        p.getWorld().playSound(p.getLocation(), "entity.firework_rocket.launch", SoundCategory.PLAYERS, 2f, 0.8f);
        acts.run(p, 2, 15 * TICKS, i -> {
            if (i < 15) p.getWorld().spawnParticle(Particle.FLAME, p.getLocation(), 12, 0.15, 0.1, 0.15, 0.04);
            if (i == 15) {
                p.getWorld().playSound(p.getLocation(), "entity.firework_rocket.large_blast", SoundCategory.PLAYERS, 3f, 1f);
                confetti(p.getLocation());
                p.addPotionEffect(new PotionEffect(slow, 25 * TICKS, 0, false, false, false));
            }
            if (i > 30 && standing(p)) acts.end(p.getUniqueId());
        }, () -> {
            if (standing(p)) p.removePotionEffect(slow); // still in the air they keep it until it ends by itself
        });
        return null;
    }

    private void tnt(Player p) {
        List<Entity> mine = new ArrayList<>();
        for (int i = 0; i < TNT; i++) {
            Location at = p.getLocation().add(random.nextDouble() * 8 - 4, Math.min(room(p, 8), 5 + random.nextDouble() * 3), random.nextDouble() * 8 - 4);
            if (!at.getBlock().isPassable()) continue;
            int fuse = 45 + random.nextInt(30);
            mine.add(prop(p.getWorld(), at, TNTPrimed.class, t -> {
                t.setFuseTicks(fuse);
                t.setYield(0);
                t.setIsIncendiary(false);
            }));
        }
        p.getWorld().playSound(p.getLocation(), "entity.tnt.primed", SoundCategory.BLOCKS, 1f, 1f);
        acts.run(p, 5 * TICKS, 2, i -> { }, () -> mine.forEach(this::remove));
    }

    /** Only on their screen: the server puts them back up as soon as they fall. */
    private void hole(Player p) {
        List<Block> gone = new ArrayList<>();
        Block feet = p.getLocation().getBlock();
        BlockData air = Material.AIR.createBlockData();
        acts.run(p, 5, 12, i -> {
            if (i > 0) return;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 1; y <= 12; y++) gone.add(feet.getRelative(x, -y, z));
            for (Block b : gone) p.sendBlockChange(b.getLocation(), air);
            p.playSound(p.getLocation(), "entity.enderman.teleport", SoundCategory.MASTER, 1f, 0.5f);
        }, () -> real(p, gone));
    }

    private void jail(Player p) {
        List<Block> bars = new ArrayList<>();
        Block feet = p.getLocation().getBlock();
        for (int y = 0; y <= 2; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            Block b = feet.getRelative(x, y, z);
            if ((y == 2 || x != 0 || z != 0) && b.isPassable()) bars.add(b);
        }
        BlockData bar = Material.IRON_BARS.createBlockData();
        BlockData roof = Material.IRON_BLOCK.createBlockData();
        acts.run(p, 4, 10 * TICKS / 4, i -> {
            for (Block b : bars) p.sendBlockChange(b.getLocation(), b.getY() == feet.getY() + 2 ? roof : joined(bar, b, feet)); // also after they broke one
            if (i > 0) return;
            p.playSound(p.getLocation(), "block.iron_door.close", SoundCategory.MASTER, 1f, 0.6f);
            p.showTitle(Title.title(Component.text("§c" + Msg.tr(p, "Jail!")), Component.text("§7" + Msg.tr(p, "You know what you did.")), Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(300))));
        }, () -> {
            real(p, bars);
            if (p.isOnline()) p.playSound(p.getLocation(), "block.iron_door.open", SoundCategory.MASTER, 1f, 0.6f);
        });
    }

    /** Bars that hold on to the bars beside them. */
    private static BlockData joined(BlockData bar, Block b, Block feet) {
        org.bukkit.block.data.MultipleFacing out = (org.bukkit.block.data.MultipleFacing) bar.clone();
        for (BlockFace face : new BlockFace[] {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST}) {
            int x = b.getX() + face.getModX() - feet.getX();
            int z = b.getZ() + face.getModZ() - feet.getZ();
            out.setFace(face, Math.max(Math.abs(x), Math.abs(z)) == 1);
        }
        return out;
    }

    private void diamonds(Player p) {
        List<Block> ore = new ArrayList<>();
        Block middle = p.getLocation().getBlock();
        for (int tries = 0; tries < 6000 && ore.size() < DIAMONDS; tries++) {
            Block b = middle.getRelative(random.nextInt(25) - 12, random.nextInt(11) - 5, random.nextInt(25) - 12);
            if (!b.getType().isOccluding() || b.getState() instanceof org.bukkit.block.TileState || close(p, b) || ore.contains(b)) continue;
            for (BlockFace face : new BlockFace[] {BlockFace.UP, BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST}) {
                if (b.getRelative(face).isPassable()) {
                    ore.add(b);
                    break;
                }
            }
        }
        BlockData shown = Material.DIAMOND_ORE.createBlockData();
        List<Block> left = new ArrayList<>(ore);
        acts.run(p, 3, 60 * TICKS / 3, i -> {
            if (i == 0) {
                for (Block b : left) p.sendBlockChange(b.getLocation(), shown);
                p.playSound(p.getLocation(), "block.amethyst_block.chime", SoundCategory.MASTER, 2f, 1.2f);
            }
            left.removeIf(b -> {
                if (!close(p, b)) return false;
                real(p, List.of(b));
                p.playSound(b.getLocation(), "entity.item.pickup", SoundCategory.MASTER, 1f, 0.5f);
                p.spawnParticle(Particle.CLOUD, b.getLocation().add(0.5, 0.8, 0.5), 5, 0.3, 0.3, 0.3, 0.02);
                return true;
            });
        }, () -> real(p, left));
    }

    private static boolean close(Player p, Block b) {
        return b.getWorld() != p.getWorld() || b.getLocation().add(0.5, 0.5, 0.5).distanceSquared(p.getLocation().add(0, 1, 0)) < 3 * 3;
    }

    // ---- what they share

    private static void real(Player p, List<Block> blocks) {
        if (p.isOnline()) for (Block b : blocks) if (b.getWorld() == p.getWorld()) p.sendBlockChange(b.getLocation(), b.getBlockData());
    }

    private <T extends Entity> T prop(World world, Location at, Class<T> kind, java.util.function.Consumer<T> how) {
        return mark(world.spawn(at, kind, e -> {
            e.setPersistent(false);
            e.setInvulnerable(true);
            e.addScoreboardTag(TAG);
            if (e instanceof LivingEntity body) {
                body.setCanPickupItems(false);
                body.setRemoveWhenFarAway(false);
            }
            if (e instanceof Ageable animal) animal.setBreed(false);
            how.accept(e);
        }));
    }

    private <T extends Entity> T mark(T e) {
        e.setPersistent(false);
        e.addScoreboardTag(TAG);
        props.add(e);
        return e;
    }

    private void remove(Entity e) {
        if (e == null) return;
        props.remove(e);
        e.remove();
    }

    private static void confetti(Location at) {
        World world = at.getWorld();
        world.playSound(at, "entity.firework_rocket.twinkle", SoundCategory.NEUTRAL, 2f, 1f);
        for (Color colour : List.of(Color.RED, Color.YELLOW, Color.LIME, Color.AQUA, Color.FUCHSIA)) {
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(at) < 48 * 48) p.spawnParticle(dust(), at.clone().add(0, 1, 0), 25, 1.2, 0.9, 1.2, 0, new Particle.DustOptions(colour, 1.6f));
            }
        }
    }

    /** Has another name since Minecraft 1.20.5. */
    private static Particle dust() {
        for (Particle one : Particle.values()) if (one.name().equals("REDSTONE") || one.name().equals("DUST")) return one;
        return Particle.CLOUD;
    }

    private static ItemStack face(Player p) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        head.editMeta(SkullMeta.class, m -> m.setPlayerProfile(p.getPlayerProfile()));
        return head;
    }

    private static ItemStack black(Material leather) {
        ItemStack item = new ItemStack(leather);
        item.editMeta(LeatherArmorMeta.class, m -> m.setColor(Color.BLACK));
        return item;
    }

    private static Location behind(Player p, double far) {
        return p.getLocation().subtract(p.getLocation().getDirection().setY(0).multiply(far));
    }

    /** Behind their back. */
    private static Predicate<Location> back(Player p) {
        Vector ahead = p.getLocation().getDirection().setY(0);
        return at -> at.toVector().subtract(p.getLocation().toVector()).setY(0).dot(ahead) < 0;
    }

    private static Predicate<Location> any() {
        return at -> true;
    }

    /** Safe ground at about their height, so far away from them; null when there is none. */
    private Location spot(Player p, double least, double most, Predicate<Location> fits) {
        for (int tries = 0; tries < 60; tries++) {
            double angle = random.nextDouble() * 2 * Math.PI;
            double far = least + random.nextDouble() * (most - least);
            Location at = p.getLocation().add(Math.cos(angle) * far, 3, Math.sin(angle) * far);
            at.setX(at.getBlockX() + 0.5);
            at.setY(at.getBlockY());
            at.setZ(at.getBlockZ() + 0.5);
            if (!at.isChunkLoaded() || !fits.test(at)) continue;
            for (int down = 0; down < 7; down++, at.subtract(0, 1, 0)) if (safe(at)) return at;
        }
        return null;
    }

    /** Free blocks above their head, up to so many. */
    private static int room(Player p, int most) {
        Block head = p.getEyeLocation().getBlock();
        int free = 0;
        while (free < most && head.getRelative(0, free + 1, 0).isPassable()) free++;
        return free;
    }

    /** On the ground and on their own feet: the only time it is safe to move somebody. */
    @SuppressWarnings("deprecation") // isOnGround is what the client says; here that is good enough
    static boolean standing(Player p) {
        return p.isOnGround() && !p.isFlying() && !p.isGliding() && !p.isInsideVehicle() && !p.isSleeping()
                && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR;
    }

    /** Still room to stand there, and still something under the feet. */
    static boolean safe(Location at) {
        Block feet = at.getBlock();
        Block under = at.clone().subtract(0, 0.2, 0).getBlock();
        return feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable() && feet.getType() != Material.FIRE && feet.getType() != Material.SOUL_FIRE
                && under.getType().isSolid() && under.getType() != Material.MAGMA_BLOCK && !Tag.CAMPFIRES.isTagged(under.getType()) && under.getType() != Material.CACTUS;
    }

    private void safe(Player p, int seconds) {
        unhurt.put(p.getUniqueId(), System.currentTimeMillis() + seconds * 1000L);
    }

    void left(Player p) {
        unhurt.remove(p.getUniqueId());
    }

    // ---- nothing of it does harm

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || unhurt.getOrDefault(p.getUniqueId(), 0L) < System.currentTimeMillis()) return;
        switch (e.getCause()) {
            case FALL, FALLING_BLOCK, SUFFOCATION, FLY_INTO_WALL -> e.setCancelled(true);
            default -> { }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrime(ExplosionPrimeEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        confetti(e.getEntity().getLocation());
        remove(e.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLand(EntityChangeBlockEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(TAG)) return;
        e.setCancelled(true);
        if (e.getEntity() instanceof FallingBlock) clang(e.getEntity().getLocation());
        remove(e.getEntity());
    }

    /** No leads, buckets or name tags on what is not here to stay. */
    @EventHandler(ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent e) {
        if (e.getRightClicked().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onUseAt(org.bukkit.event.player.PlayerInteractAtEntityEvent e) {
        onUse(e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent e) {
        if (e.getEntity().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking() && farting.contains(e.getPlayer().getUniqueId())) toot(e.getPlayer());
    }
}
