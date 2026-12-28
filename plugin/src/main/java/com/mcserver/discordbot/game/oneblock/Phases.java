package com.mcserver.discordbot.game.oneblock;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.List;
import java.util.random.RandomGenerator;

import static org.bukkit.Material.*;

/** What the one block turns into, and what comes with it, by how often it was broken. Pure. */
final class Phases {

    /** @param from broken blocks at which the phase begins @param gifts what comes with its beginning; a block listed twice comes twice as often */
    record Phase(String name, int from, List<Material> gifts, List<Material> blocks, List<EntityType> mobs, List<Material> loot) { }

    /** Sand and gravel would fall into the void, so they only come out of chests. */
    static final List<Phase> ALL = List.of(
            new Phase("Plains", 0, List.of(),
                    List.of(GRASS_BLOCK, GRASS_BLOCK, GRASS_BLOCK, DIRT, DIRT, OAK_LOG, OAK_LOG, OAK_LOG, BIRCH_LOG, PUMPKIN, CLAY),
                    List.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN),
                    List.of(OAK_SAPLING, BIRCH_SAPLING, WHEAT_SEEDS, APPLE, BREAD, BONE_MEAL, SUGAR_CANE, CARROT)),
            new Phase("Underground", 150, List.of(STONE_PICKAXE, TORCH, WATER_BUCKET),
                    List.of(STONE, STONE, STONE, COBBLESTONE, ANDESITE, DIORITE, COAL_ORE, COAL_ORE, IRON_ORE, IRON_ORE, COPPER_ORE, DIRT, OAK_LOG),
                    List.of(EntityType.ZOMBIE, EntityType.SPIDER, EntityType.SKELETON, EntityType.SHEEP),
                    List.of(TORCH, COAL, RAW_IRON, GRAVEL, BUCKET, BREAD, LADDER, LEATHER)),
            new Phase("Frozen land", 400, List.of(LEATHER_BOOTS, SPRUCE_SAPLING, CAMPFIRE),
                    List.of(SNOW_BLOCK, SNOW_BLOCK, PACKED_ICE, BLUE_ICE, SPRUCE_LOG, SPRUCE_LOG, STONE, STONE, IRON_ORE, COAL_ORE, LAPIS_ORE, DIRT),
                    List.of(EntityType.RABBIT, EntityType.WOLF, EntityType.FOX, EntityType.STRAY),
                    List.of(SPRUCE_SAPLING, SWEET_BERRIES, POWDER_SNOW_BUCKET, IRON_INGOT, SALMON, POTATO)),
            new Phase("Ocean", 700, List.of(FISHING_ROD, OAK_BOAT, KELP),
                    List.of(PRISMARINE, PRISMARINE, DARK_PRISMARINE, SEA_LANTERN, WET_SPONGE, DRIED_KELP_BLOCK, MUD, CLAY, MANGROVE_LOG, STONE, IRON_ORE, GOLD_ORE),
                    List.of(EntityType.DROWNED, EntityType.TURTLE, EntityType.FROG),
                    List.of(COD, KELP, SEA_PICKLE, SAND, NAUTILUS_SHELL, WATER_BUCKET, MANGROVE_PROPAGULE, LILY_PAD)),
            new Phase("Jungle", 1050, List.of(IRON_AXE, COCOA_BEANS, JUNGLE_SAPLING),
                    List.of(MOSS_BLOCK, MOSS_BLOCK, JUNGLE_LOG, JUNGLE_LOG, GRASS_BLOCK, MOSSY_COBBLESTONE, STONE, EMERALD_ORE, LAPIS_ORE, REDSTONE_ORE, MELON),
                    List.of(EntityType.CHICKEN, EntityType.PARROT, EntityType.OCELOT, EntityType.CREEPER, EntityType.SPIDER),
                    List.of(JUNGLE_SAPLING, COCOA_BEANS, BAMBOO, EMERALD, MELON_SEEDS, BOOK, VINE)),
            new Phase("Red desert", 1400, List.of(IRON_CHESTPLATE, LAVA_BUCKET, CACTUS),
                    List.of(RED_SANDSTONE, RED_SANDSTONE, SANDSTONE, TERRACOTTA, ORANGE_TERRACOTTA, ACACIA_LOG, IRON_ORE, GOLD_ORE, GOLD_ORE, REDSTONE_ORE, DIAMOND_ORE),
                    List.of(EntityType.HUSK, EntityType.RABBIT, EntityType.SKELETON, EntityType.SPIDER),
                    List.of(SAND, RED_SAND, CACTUS, GOLD_INGOT, ACACIA_SAPLING, GUNPOWDER, SADDLE)),
            new Phase("Nether", 1800, List.of(FLINT_AND_STEEL, GOLDEN_HELMET, NETHER_WART),
                    List.of(NETHERRACK, NETHERRACK, NETHERRACK, BASALT, BLACKSTONE, SOUL_SOIL, NETHER_BRICKS, NETHER_QUARTZ_ORE, NETHER_GOLD_ORE, GLOWSTONE, OBSIDIAN, CRIMSON_STEM, WARPED_STEM),
                    List.of(EntityType.BLAZE, EntityType.MAGMA_CUBE, EntityType.WITHER_SKELETON, EntityType.STRIDER),
                    List.of(NETHER_WART, BLAZE_ROD, MAGMA_CREAM, SOUL_SAND, CRYING_OBSIDIAN, GHAST_TEAR, GOLD_INGOT)),
            new Phase("Flower valley", 2250, List.of(DIAMOND_PICKAXE, BEE_NEST, CHERRY_SAPLING),
                    List.of(GRASS_BLOCK, CHERRY_LOG, CHERRY_LOG, OAK_LOG, HONEYCOMB_BLOCK, HAY_BLOCK, AMETHYST_BLOCK, CALCITE, STONE, DIAMOND_ORE, EMERALD_ORE, IRON_ORE),
                    List.of(EntityType.HORSE, EntityType.COW, EntityType.BEE, EntityType.CAT, EntityType.ALLAY),
                    List.of(CHERRY_SAPLING, PINK_PETALS, HONEY_BOTTLE, GOLDEN_CARROT, EXPERIENCE_BOTTLE, NAME_TAG, DIAMOND)),
            new Phase("Deep dark", 2700, List.of(SHIELD, GOLDEN_APPLE, ARROW),
                    List.of(DEEPSLATE, DEEPSLATE, DEEPSLATE, TUFF, SCULK, DEEPSLATE_IRON_ORE, DEEPSLATE_GOLD_ORE, DEEPSLATE_REDSTONE_ORE, DEEPSLATE_DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, RAW_IRON_BLOCK, OBSIDIAN),
                    List.of(EntityType.CAVE_SPIDER, EntityType.CREEPER, EntityType.ZOMBIE, EntityType.WITCH, EntityType.SKELETON),
                    List.of(EXPERIENCE_BOTTLE, DIAMOND, ECHO_SHARD, GLOW_BERRIES, GOLDEN_APPLE, ENDER_PEARL, TNT)),
            new Phase("The End", 3200, List.of(ENDER_CHEST, ENDER_EYE, CHORUS_FLOWER),
                    List.of(END_STONE, END_STONE, END_STONE, END_STONE_BRICKS, PURPUR_BLOCK, PURPUR_PILLAR, OBSIDIAN, DIAMOND_BLOCK, ANCIENT_DEBRIS, ANCIENT_DEBRIS, NETHERITE_BLOCK),
                    List.of(EntityType.ENDERMAN, EntityType.ENDERMAN, EntityType.ENDERMITE, EntityType.SHULKER),
                    List.of(ENDER_PEARL, CHORUS_FRUIT, SHULKER_SHELL, DIAMOND, END_CRYSTAL, DRAGON_BREATH, TOTEM_OF_UNDYING)));

    /** Here the last phase is done. */
    static final int END = 4000;

    private static final int CHEST_IN = 40;
    private static final int MOB_IN = 30;

    private Phases() { }

    /** How far along a block is that was broken so often, when every phase takes {@code percent} of its usual time. */
    static int scaled(int broken, int percent) {
        return (int) Math.min(Integer.MAX_VALUE, broken * 100L / percent);
    }

    /** How often a block has to be broken until a phase begins, the reverse of {@link #scaled}. */
    static int breaks(Phase phase, int percent) {
        return (int) ((phase.from() * (long) percent + 99) / 100);
    }

    static Phase at(int broken) {
        Phase now = ALL.get(0);
        for (Phase p : ALL) if (broken >= p.from()) now = p;
        return now;
    }

    /** The phase after this one, or null. */
    static Phase next(int broken) {
        for (Phase p : ALL) if (p.from() > broken) return p;
        return null;
    }

    /** The first block of each phase is its first, so the start is always grass. */
    static Material block(int broken, RandomGenerator chance) {
        // After the end a block of any phase can come.
        Phase p = broken > END ? ALL.get(chance.nextInt(ALL.size())) : at(broken);
        if (broken == p.from()) return p.blocks().get(0);
        if (chance.nextInt(CHEST_IN) == 0) return CHEST;
        return p.blocks().get(chance.nextInt(p.blocks().size()));
    }

    /** A creature that appears with this block, or null. */
    static EntityType mob(int broken, RandomGenerator chance) {
        if (broken < 10 || chance.nextInt(MOB_IN) != 0) return null;
        List<EntityType> mobs = at(broken).mobs();
        return mobs.get(chance.nextInt(mobs.size()));
    }
}
