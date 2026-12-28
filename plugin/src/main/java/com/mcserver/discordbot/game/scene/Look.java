package com.mcserver.discordbot.game.scene;

/** What a generated map is made of. Only blocks that have the same name from Minecraft 1.20.1 on. Pure. */
public enum Look {
    MEADOW("grass_block", "dirt", "stone", "stone_bricks", "polished_andesite", "smooth_stone", "stone_brick_wall", "lantern", "oak_log", "water", "poppy", "dandelion", "oxeye_daisy"),
    BLOSSOM("grass_block", "dirt", "stone", "cherry_planks", "smooth_quartz", "pink_terracotta", "cherry_fence", "lantern", "stripped_cherry_log", "water", "pink_tulip", "azure_bluet", "allium"),
    DESERT("smooth_sandstone", "sandstone", "sandstone", "cut_sandstone", "smooth_red_sandstone", "orange_terracotta", "sandstone_wall", "lantern", "chiseled_sandstone", "water", "dead_bush", "dead_bush", "dead_bush"),
    FROST("snow_block", "snow_block", "stone", "spruce_planks", "polished_diorite", "light_blue_terracotta", "spruce_fence", "soul_lantern", "spruce_log", "blue_ice", "fern", "fern", "fern"),
    EMBER("crimson_nylium", "netherrack", "blackstone", "polished_blackstone_bricks", "red_nether_bricks", "nether_bricks", "polished_blackstone_brick_wall", "lantern", "crimson_stem", "lava", "crimson_roots", "crimson_fungus", "crimson_roots"),
    ENDER("end_stone", "end_stone", "end_stone", "end_stone_bricks", "purpur_block", "obsidian", "end_stone_brick_wall", "end_rod", "purpur_pillar", "obsidian", null, null, null);

    /** The top of the ground, what lies below it and deep down. */
    public final String top, under, deep;
    /** Walls, a pale floor, a floor in another colour. */
    public final String brick, floor, accent;
    public final String fence, lamp, post, pool;
    final String[] flowers;

    Look(String top, String under, String deep, String brick, String floor, String accent, String fence, String lamp, String post, String pool, String... flowers) {
        this.top = top;
        this.under = under;
        this.deep = deep;
        this.brick = brick;
        this.floor = floor;
        this.accent = accent;
        this.fence = fence;
        this.lamp = lamp;
        this.post = post;
        this.pool = pool;
        this.flowers = flowers;
    }

    public static Look of(int n) {
        return values()[Math.floorMod(n, values().length)];
    }
}
