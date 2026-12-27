package com.mcserver.discordbot.game.gui;

import java.util.Set;

/** The categories in which people look for an item. Goes by the names of items, so it knows those of any version. Pure. */
public enum ItemGroup {
    GEAR("Weapons, tools and armour", "DIAMOND_SWORD"),
    COMBAT("Fighting", "END_CRYSTAL"),
    MATERIALS("Ores and materials", "DIAMOND"),
    FOOD("Food and farming", "COOKED_BEEF"),
    WOOD("Wood", "OAK_LOG"),
    STONE("Stone", "STONE_BRICKS"),
    COLOURS("Colours", "RED_WOOL"),
    NATURE("Nature", "GRASS_BLOCK"),
    OTHER("Redstone and more", "REDSTONE");

    public final String label;
    public final String icon;

    ItemGroup(String label, String icon) {
        this.label = label;
        this.icon = icon;
    }

    private static final Set<String> FIGHT = Set.of("END_CRYSTAL", "OBSIDIAN", "CRYING_OBSIDIAN", "RESPAWN_ANCHOR", "GLOWSTONE", "TOTEM_OF_UNDYING", "GOLDEN_APPLE", "ENCHANTED_GOLDEN_APPLE", "ENDER_PEARL",
            "EXPERIENCE_BOTTLE", "TNT", "COBWEB", "ARROW", "SPECTRAL_ARROW", "FIREWORK_ROCKET", "WIND_CHARGE", "FIRE_CHARGE", "SNOWBALL", "EGG", "SHULKER_BOX", "ENDER_CHEST", "WATER_BUCKET", "LAVA_BUCKET", "POTION", "SPLASH_POTION", "LINGERING_POTION", "MILK_BUCKET");
    private static final Set<String> WOODS = Set.of("OAK", "SPRUCE", "BIRCH", "JUNGLE", "ACACIA", "CHERRY", "MANGROVE", "BAMBOO", "CRIMSON", "WARPED", "DARK_OAK", "PALE_OAK", "STRIPPED");
    private static final Set<String> DYES = Set.of("WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE", "YELLOW", "LIME", "PINK", "GRAY", "LIGHT_GRAY", "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN", "RED", "BLACK");
    private static final Set<String> COLOURED = Set.of("WOOL", "CARPET", "CONCRETE", "CONCRETE_POWDER", "TERRACOTTA", "GLAZED_TERRACOTTA", "STAINED_GLASS", "STAINED_GLASS_PANE", "BED", "BANNER", "CANDLE", "DYE", "SHULKER_BOX", "HARNESS", "BUNDLE");
    private static final Set<String> FARM = Set.of("WHEAT", "WHEAT_SEEDS", "MELON_SEEDS", "PUMPKIN_SEEDS", "BEETROOT_SEEDS", "TORCHFLOWER_SEEDS", "PITCHER_POD", "SUGAR", "SUGAR_CANE", "COCOA_BEANS", "NETHER_WART", "PUMPKIN", "CARVED_PUMPKIN", "MELON", "HAY_BLOCK", "CAKE", "BONE_MEAL", "CACTUS", "HONEY_BOTTLE");
    private static final Set<String> LOOT = Set.of("COAL", "CHARCOAL", "DIAMOND", "EMERALD", "LAPIS_LAZULI", "QUARTZ", "AMETHYST_SHARD", "FLINT", "STICK", "STRING", "FEATHER", "GUNPOWDER", "LEATHER", "RABBIT_HIDE", "BONE", "SLIME_BALL", "MAGMA_CREAM", "BLAZE_ROD",
            "BLAZE_POWDER", "BREEZE_ROD", "GHAST_TEAR", "ENDER_EYE", "PAPER", "BOOK", "NETHER_STAR", "PHANTOM_MEMBRANE", "SHULKER_SHELL", "PRISMARINE_SHARD", "PRISMARINE_CRYSTALS", "NAUTILUS_SHELL", "HEART_OF_THE_SEA", "INK_SAC", "GLOW_INK_SAC",
            "GLOWSTONE_DUST", "NETHER_BRICK", "BRICK", "CLAY_BALL", "HONEYCOMB", "ECHO_SHARD", "ARMADILLO_SCUTE", "TURTLE_SCUTE", "SCUTE", "DRAGON_BREATH", "RABBIT_FOOT", "FERMENTED_SPIDER_EYE", "RESIN_CLUMP", "DISC_FRAGMENT_5", "POPPED_CHORUS_FRUIT");
    private static final String GEAR_END = ".*(SWORD|PICKAXE|_AXE|SHOVEL|_HOE|SPEAR|HELMET|CHESTPLATE|LEGGINGS|BOOTS|_HORSE_ARMOR|_NAUTILUS_ARMOR)";
    private static final Set<String> TOOLS = Set.of("BOW", "CROSSBOW", "TRIDENT", "MACE", "SHIELD", "ELYTRA", "SHEARS", "FLINT_AND_STEEL", "FISHING_ROD", "BRUSH", "SPYGLASS", "COMPASS", "CLOCK", "LEAD", "SADDLE", "BUCKET", "WOLF_ARMOR", "RECOVERY_COMPASS", "CARROT_ON_A_STICK",
            "WARPED_FUNGUS_ON_A_STICK", "NAME_TAG");
    private static final String PLANTS = ".*(SAPLING|LEAVES|FLOWER|TULIP|ORCHID|DANDELION|POPPY|ALLIUM|AZALEA|DAISY|LILAC|PEONY|ROSE|MOSS|VINE|ROOTS|FUNGUS|MUSHROOM|CORAL|GRASS|FERN|DIRT|SAND|GRAVEL|MUD|CLAY|SNOW|ICE|PODZOL|MYCELIUM|SCULK|SPONGE|KELP|LILY|DRIPLEAF|PROPAGULE|BLOSSOM|PETALS|LITTER|BUSH|NYLIUM|SOUL_SOIL|BLUET|CORNFLOWER|EYEBLOSSOM|LICHEN|PITCHER_PLANT|SEA_PICKLE|FROGSPAWN|FROGLIGHT|WART_BLOCK|SHROOMLIGHT|HONEY_BLOCK|HONEYCOMB_BLOCK|BEE_NEST|DEAD_BUSH|HANGING_MOSS).*";
    private static final String ROCK = ".*(STONE|DEEPSLATE|GRANITE|DIORITE|ANDESITE|TUFF|BASALT|CALCITE|BRICK|PRISMARINE|QUARTZ|PURPUR|NETHERRACK|COPPER|OBSIDIAN|RESIN).*";

    /**
     * @param item   the name of a material, upper case
     * @param edible it can be eaten
     */
    public static ItemGroup of(String item, boolean edible) {
        if (FIGHT.contains(item) || item.startsWith("TIPPED_")) return COMBAT;
        if (item.matches(GEAR_END) || TOOLS.contains(item)) return GEAR;
        if (edible || FARM.contains(item)) return FOOD;
        if (LOOT.contains(item) || item.matches("(RAW_)?(IRON|GOLD|COPPER|NETHERITE)_(INGOT|NUGGET|SCRAP)|RAW_(IRON|GOLD|COPPER)|(RAW_)?(IRON|GOLD|DIAMOND|EMERALD|LAPIS|COAL|NETHERITE)_BLOCK|ANCIENT_DEBRIS|.*_ORE|.*_SMITHING_TEMPLATE")) return MATERIALS;
        for (String dye : DYES) if (item.startsWith(dye + "_") && COLOURED.contains(item.substring(dye.length() + 1))) return COLOURS;
        if (item.matches(".*(REDSTONE|MUSIC_DISC|BUTTON|PRESSURE_PLATE|_RAIL|MINECART).*")) return OTHER;
        if (item.equals("BAMBOO") || item.matches(PLANTS) && !item.matches("(SMOOTH_|CUT_|CHISELED_)?(RED_)?SANDSTONE.*|MUD_BRICK.*")) return NATURE;
        for (String wood : WOODS) if (item.startsWith(wood + "_")) return WOOD;
        if (item.matches(ROCK) || item.matches(".*MUD_BRICK.*")) return STONE;
        return OTHER;
    }
}
