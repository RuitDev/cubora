package com.mcserver.discordbot.game.worlds;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The kinds of world the worlds module can make, and what each starts with. Pure. */
public enum WorldKind {
    SURVIVAL("Survival", "An ordinary Minecraft world with its own Nether and End", "villager", "GRASS_BLOCK", null, false, true, Set.of(), Map.of()),
    LIFESTEAL("Lifesteal", "Survival where every kill takes a heart", "vindicator", "GOLDEN_APPLE", "hearts", false, true, Set.of("claims", "backpacks"), Map.of("pvp", "on")),
    HARDCORE("Hardcore", "Survival with only a few lives", "wither_skeleton", "WITHER_SKELETON_SKULL", "hardcore", false, true,
            Set.of("homes", "rtp", "backpacks", "economy", "kits", "rewards", "quests", "crates"), Map.of("difficulty", "hard")),
    CRYSTAL("Crystal SMP", "Fight with crystals, trade, and grow rich", "evoker", "END_CRYSTAL", null, false, true, Set.of("claims", "protection", "sheep"), Map.of("pvp", "on"),
            List.of("economy", "shop", "orders", "auction", "bounties", "homes", "tpa", "rtp", "trade", "combatlog", "clans")),
    CREATIVE("Creative", "Flat land where everyone builds freely", "llama", "BRICKS", null, true, false,
            Set.of("economy", "claims", "protection", "achievements", "kits", "rewards", "quests", "crates"), Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "always-day", "on", "clear-weather", "on")),
    PLOTS("Creative Plots", "Build on a plot of your own", "sheep", "SCAFFOLDING", "plots", true, false,
            Set.of("economy", "claims", "protection", "achievements", "kits", "rewards", "quests", "crates"), Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "always-day", "on", "clear-weather", "on")),
    SKYBLOCK("Skyblock", "Grow an island in the sky", "turtle", "OAK_SAPLING", "islands", false, false,
            Set.of("economy", "claims", "protection", "rtp", "backpacks", "kits", "rewards"), Map.of("islands", "together")),
    FUN("Challenges", "Survival with a twist: drops x100, tiny players, rising lava", "parrot", "SLIME_BLOCK", "twists", false, true,
            Set.of("economy", "claims", "protection", "kits", "rewards"), Map.of("twist", "off")),
    MANHUNT("Manhunt", "Kill the dragon while the others hunt you", "pillager", "COMPASS", "manhunt", false, true,
            Set.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "rewards", "achievements"), Map.of("pvp", "on", "keep-inventory", "off")),
    FACTIONS("Team Land Claims", "Teams claim land and fight over it", "iron_golem", "SHIELD", "factions", false, true,
            Set.of("claims"), Map.of("pvp", "on")),
    DUELS("Duels", "One against one, Bridge, TNT Run, Spleef and team fights, all in one lobby", "piglin", "IRON_SWORD", "arenas", false, false,
            Set.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "blocklog", "rewards", "jobs", "quests", "achievements", "workstations", "combatlog", "sheep",
                    "oldcombat", "orders", "veinminer"),
            Map.of("pvp", "on", "monsters", "off", "always-day", "on", "clear-weather", "on", "keep-inventory", "on")),
    CHAOS("Crystal Chaos", "Jump into the hole and fight everyone with crystals, mace and elytra", "evoker", "END_CRYSTAL", null, false, false,
            Set.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "blocklog", "rewards", "jobs", "quests", "achievements", "workstations", "combatlog", "sheep",
                    "oldcombat", "orders", "veinminer"),
            Map.of("pvp", "on", "monsters", "off", "always-day", "on", "clear-weather", "on", "keep-inventory", "on")),
    PARKOUR("Parkour", "Four courses up a tree, a temple, a spire and a tower, with best times", "frog", "FEATHER", null, false, false,
            Set.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "blocklog", "rewards", "jobs", "quests", "achievements", "workstations", "combatlog", "sheep",
                    "oldcombat", "orders", "veinminer"),
            Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "fall-damage", "off", "explosions", "off", "always-day", "on", "clear-weather", "on", "keep-inventory", "on")),
    ENDLESS("Endless Parkour", "The way never ends, alone or in a race against a friend", "rabbit", "RABBIT_FOOT", null, false, false,
            Set.of("homes", "warps", "tpa", "rtp", "economy", "trade", "kits", "claims", "protection", "blocklog", "rewards", "jobs", "quests", "achievements", "workstations", "combatlog", "sheep",
                    "oldcombat", "orders", "veinminer"),
            Map.of("pvp", "off", "monsters", "off", "mob-damage", "off", "fall-damage", "off", "explosions", "off", "always-day", "on", "clear-weather", "on", "keep-inventory", "on")),
    ONEBLOCK("One Block", "One block in the sky that comes back when you break it", "turtle", "DIRT", "oneblock", false, false,
            Set.of("claims", "protection", "rtp"), Map.of());

    /** Modules that make a mode of their own: in a new world only the one its kind needs is on. */
    static final Set<String> MODES = Set.of("hearts", "hardcore", "factions", "roleplay", "twists", "oneblock");
    /** Where items are free these would turn them into money, or carry them into another world. */
    /** Gear that comes by day makes no sense where it is free or a round is short. */
    private static final String UNLOCKS = "unlocks";
    static final Set<String> NOT_WITH_FREE_ITEMS = Set.of("shop", "chestshops", "auction", "banknotes", "backpacks", "crates", "hearts", "hardcore");

    final String label;
    final String about;
    /** The mob of its figure in the hub. */
    final String look;
    final String icon;
    /** The module without which this world makes no sense, or null. */
    final String needs;
    final boolean creative;
    final boolean dimensions;
    /** Features that are off here when the world is made, besides {@link #MODES}. What needs one of them is off too. */
    final Set<String> without;
    final Map<String, String> rules;
    /** Features that are switched on here when the world is made. */
    final List<String> with;

    WorldKind(String label, String about, String look, String icon, String needs, boolean creative, boolean dimensions, Set<String> without, Map<String, String> rules) {
        this(label, about, look, icon, needs, creative, dimensions, without, rules, List.of());
    }

    WorldKind(String label, String about, String look, String icon, String needs, boolean creative, boolean dimensions, Set<String> without, Map<String, String> rules, List<String> with) {
        this.with = with;
        this.label = label;
        this.about = about;
        this.look = look;
        this.icon = icon;
        this.needs = needs;
        this.creative = creative;
        this.dimensions = dimensions;
        this.without = without;
        this.rules = rules;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Plots and islands live in one world each, which their module owns. */
    boolean many() {
        return this != PLOTS && this != SKYBLOCK;
    }

    /** Built by Cubora, block for block: nobody changes anything there and there is no land to look for. */
    boolean built() {
        return this == DUELS || this == CHAOS || this == PARKOUR || this == ENDLESS;
    }

    /** Kinds of which a server has one at most. */
    boolean single() {
        return !many() || this == MANHUNT || this == FACTIONS || built();
    }

    /** Items here cost nothing or are wiped, so they never leave, also when worlds share their items. */
    boolean ownItems() {
        return creative || this == FUN || this == MANHUNT || built();
    }

    boolean locked(String module) {
        return ownItems() && (NOT_WITH_FREE_ITEMS.contains(module) || module.equals(UNLOCKS));
    }

    static WorldKind find(String id) {
        for (WorldKind k : values()) if (k.id().equalsIgnoreCase(id)) return k;
        return null;
    }

    static List<String> ids() {
        return java.util.Arrays.stream(values()).map(WorldKind::id).toList();
    }
}
