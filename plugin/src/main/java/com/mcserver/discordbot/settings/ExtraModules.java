package com.mcserver.discordbot.settings;

import java.util.List;

/** Permission groups, chest shops, worlds, the hub, twists, Manhunt, hide among the sheep, trolls, own sounds, password login, skins and old combat: modules on top of the others. All but skins ship switched off. */
public final class ExtraModules {

    /** Ids in registration order. */
    public static final List<String> IDS = List.of("groups", "chestshops", "worlds", "hub", "twists", "manhunt", "oneblock", "sheep", "troll", "sounds", "login", "skins", "oldcombat", "mainrules", "unlocks", "gearlimits", "orders", "veinminer");

    private ExtraModules() { }

    static void register(ModuleRegistry r) {
        module(r, "groups", "Permission groups", "Groups with permissions, also for a limited time: /group. Not needed with LuckPerms.");
        integer(r, "groups.notice-days", 3, 0, 365, "Players hear at joining that a group ends within this many days (0 = on the last day only).");
        r.define(SettingDefinition.string("groups.owner", "groups", "", 20, null, "The player who runs the server. They get the Owner rank, shown before their name. Empty = nobody."));
        bool(r, "groups.crown", true, "The owner and operators have a golden crown before their name, above their head and in the player list. Works without the groups too.");

        module(r, "chestshops", "Chest shops", "Players sell and buy items from a chest with a sign: /chestshop.");
        integer(r, "chestshops.max-per-player", 10, 1, 10_000, "Shops one player may have.");
        integer(r, "chestshops.tax-percent", 0, 0, 90, "Percent of a sale that the shop owner does not get.");
        integer(r, "chestshops.create-cost", 0, 0, 1_000_000_000L, "Money it costs to make a shop.");
        bool(r, "chestshops.notify", true, "Owners hear about sales at once, and at joining what was sold while they were away.");
        bool(r, "chestshops.find", true, "/chestshop find shows everyone where an item is sold or bought.");
        integer(r, "chestshops.log-days", 90, 1, 3650, "Days the list of sales is kept.");
        r.requires("chestshops", "economy");

        module(r, "worlds", "Worlds", "Several worlds on one server, each with its own features, rules and items: /worlds.");
        bool(r, "worlds.lobby", true, "The first extra world also switches on the hub and builds it.");
        bool(r, "worlds.separate-items", true, "Every world has its own items, ender chest, XP and health. Creative worlds always do.");
        bool(r, "worlds.spawn-figures", false, "Figures for the shop and the orders stand at each world's spawn while those are on, and players who enter a world arrive there.");
        bool(r, "worlds.show-mode", false, "The player list shows who is in which world, and a title says where you arrive.");

        bool(r, "worlds.tab-own-world", false, "The player list shows only who is in the same world. Off: everyone on the server.");

        module(r, "hub", "Hub", "A lobby world with figures for the game modes and an endless parkour: /hub.");
        bool(r, "hub.on-join", true, "Players arrive at the hub when they join. The hub remembers where they were.");
        bool(r, "hub.figures", true, "Figures in the hub that lead to the game modes. The compass leads there too.");
        bool(r, "hub.auto-npcs", true, "Game modes that are switched on get a figure in the ready-made hub by themselves.");
        bool(r, "hub.always-day", true, "The sun stays up in the hub.");
        bool(r, "hub.protect", true, "Nobody can change the ready-made hub, except staff in creative mode or with /hub edit.");
        bool(r, "hub.compass", true, "Players in the hub have a compass that opens the list of game modes, and a feather that starts the parkour.");
        bool(r, "hub.double-jump", true, "In the hub, pressing jump twice throws you forward.");
        integer(r, "hub.speed", 3, 0, 3, "How fast players run in the hub (0 = as usual). It ends when they leave.");
        integer(r, "hub.jump", 3, 0, 3, "How high players jump in the hub (0 = as usual). It ends when they leave.");
        r.define(SettingDefinition.string("hub.season", "hub", "auto", 10, null, "Decorations in the ready-made hub: auto (by the date), spring, summer, autumn, winter or off."));
        bool(r, "hub.launch-pads", true, "An iron plate on an emerald block throws players far through the air. The ready-made hub has four.");
        bool(r, "hub.parkour", true, "The endless parkour, where new blocks appear as you jump.");
        bool(r, "hub.parkour-announce", true, "Everyone at the hub hears about a new parkour record.");
        bool(r, "hub.parkour-invite", true, "Players invite each other to race on the endless parkour: /parkour invite <name>.");
        integer(r, "hub.parkour-race-jumps", 30, 0, 1000, "Jumps that win a parkour race (0 = whoever falls last).");
        r.define(SettingDefinition.string("hub.welcome", "hub", "&b&lWelcome!", 100, null, "The floating text in front of arriving players, with & colours."));
        r.suggests("worlds", "hub");

        module(r, "twists", "Challenges", "Something is different in a world: drops x100, tiny players, a floor of lava and more: /challenge.");
        bool(r, "twists.pick-on-join", true, "Whoever comes into an empty Challenges world is asked what to play.");
        integer(r, "twists.random-minutes", 20, 0, 1440, "With random challenges, minutes until the next one is drawn (0 = only with /challenge roll).");
        integer(r, "twists.tiny-times", 10, 2, 16, "How many times smaller tiny players are.");
        integer(r, "twists.giant-times", 10, 2, 16, "How many times bigger giant players are.");
        integer(r, "twists.swap-minutes", 5, 1, 60, "Minutes until players swap places in Death Swap.");
        bool(r, "twists.swap-anyone", true, "Every player may choose, start and stop challenges. Off: only staff.");
        integer(r, "twists.lava-seconds", 6, 1, 60, "Seconds the rising lava takes for each block.");
        integer(r, "twists.drops-times", 100, 2, 1000, "How many times as much blocks and creatures drop with Drops x100.");
        r.requires("twists", "worlds");

        module(r, "manhunt", "Manhunt", "Runners try to kill the dragon while hunters chase them with a compass: /manhunt.");
        integer(r, "manhunt.head-start", 30, 0, 600, "Seconds the hunters have to stand still at the start.");
        integer(r, "manhunt.rejoin-minutes", 5, 0, 60, "Minutes a runner who lost the connection has to come back.");
        integer(r, "manhunt.minutes", 0, 0, 600, "Minutes the runners have to stay alive to win, also without the dragon (0 = no limit).");
        bool(r, "manhunt.compass", true, "Hunters get a compass that points at the nearest runner.");
        bool(r, "manhunt.runner-glowing", true, "Runners glow, so hunters see them through walls.");
        bool(r, "manhunt.anyone-starts", true, "Every waiting player may start the round with the item in their hotbar. Off: only staff.");
        bool(r, "manhunt.announce", true, "Everyone hears when somebody wants to play.");
        bool(r, "manhunt.keep-maps", false, "Keeps the map of a round on the disk when the next one gets a new map. Otherwise it is deleted.");
        r.requires("manhunt", "worlds");

        module(r, "oneblock", "One Block", "A single block in the sky that comes back when you break it, in ten phases up to the End: /oneblock.");
        bool(r, "oneblock.choose", true, "Every player chooses at the first visit: the block everyone shares, or one of their own.");
        bool(r, "oneblock.together", true, "When nobody is asked: everyone plays on the same block. Off: every player gets a block and an island of their own.");
        bool(r, "oneblock.void-rescue", true, "Who falls into the void is put back on the block with everything they carry, instead of dying.");
        bool(r, "oneblock.chests", true, "Now and then the block is a chest with useful things.");
        bool(r, "oneblock.creatures", true, "Now and then an animal or a monster appears on the block.");
        integer(r, "oneblock.phase-percent", 100, 10, 1000, "How long every phase takes, in percent (50 = twice as fast, 200 = twice as long).");
        r.requires("oneblock", "worlds");

        module(r, "sheep", "Hide among the sheep", "Players look like sheep in a flock and a seeker has to find them: /sheep.");
        integer(r, "sheep.flock", 30, 5, 100, "Real sheep that graze around the hidden players.");
        integer(r, "sheep.radius", 14, 6, 48, "How far from the start the flock stays, in blocks.");
        integer(r, "sheep.minutes", 4, 1, 30, "How long the sheep have to stay hidden.");
        integer(r, "sheep.head-start", 15, 0, 120, "Seconds the seeker is blind at the start.");
        integer(r, "sheep.guesses", 5, 1, 50, "Real sheep a seeker may hit before they are out.");

        module(r, "troll", "Troll commands", "30 harmless pranks: a creeper full of confetti, anvils, a rainbow sheep and more: /troll.");
        r.define(SettingDefinition.string("troll.allowed", "troll", "", 300, null, "Who may troll besides the owner: Minecraft names with commas between them."));
        bool(r, "troll.creeper", true, "A hissing creeper chases them and blows up into confetti.");
        bool(r, "troll.stare", true, "Somebody with their face stares at them, and is gone when they look.");
        bool(r, "troll.guardian", true, "A ghost screams right into their face.");
        bool(r, "troll.doors", true, "Every door around them seems to slam open and shut.");
        bool(r, "troll.sound", true, "A scary sound behind somebody's back.");
        bool(r, "troll.cave", true, "Cave noises, again and again for a few seconds.");
        bool(r, "troll.lightning", true, "Lightning strikes beside them: flash and thunder only, no fire and no damage.");
        bool(r, "troll.boom", true, "An explosion that only they see and hear. Nothing is damaged.");
        bool(r, "troll.ban", true, "A screen that says they were kicked, followed by \"just kidding\".");
        bool(r, "troll.sheep", true, "A rainbow sheep follows them wherever they go.");
        bool(r, "troll.swap", true, "They swap places with a chicken that has their name.");
        bool(r, "troll.fart", true, "For a minute, everyone hears it when they crouch.");
        bool(r, "troll.say", true, "They write something silly in the chat.");
        bool(r, "troll.giant", true, "They are four times as big for 20 seconds. Minecraft 1.20.5 or newer.");
        bool(r, "troll.tiny", true, "They are as small as a flower for 30 seconds. Minecraft 1.20.5 or newer.");
        bool(r, "troll.upsidedown", true, "Every animal and monster near them stands on its head.");
        bool(r, "troll.drunk", true, "Everything sways for 15 seconds, and so do they.");
        bool(r, "troll.credits", true, "They get the credits of the game, as if it was over.");
        bool(r, "troll.demo", true, "Minecraft tells them that this is only the demo version.");
        bool(r, "troll.song", true, "A short tune only they hear.");
        bool(r, "troll.chickens", true, "Baby chickens rain on them and vanish again.");
        bool(r, "troll.spin", true, "Their view spins round for a moment.");
        bool(r, "troll.anvil", true, "Anvils fall on their head and squash them flat. Nobody is hurt.");
        bool(r, "troll.rocket", true, "They fly up into the sky and sail back down.");
        bool(r, "troll.tnt", true, "Lit TNT rains on them, full of confetti. Nothing is damaged.");
        bool(r, "troll.hole", true, "The ground under their feet seems to be gone for a moment.");
        bool(r, "troll.jail", true, "Iron bars around them for ten seconds, which only they see.");
        bool(r, "troll.diamonds", true, "Diamonds everywhere, gone as soon as they come close.");
        bool(r, "troll.vanish", true, "Everything they carry turns into potatoes for a few seconds and comes back. Nothing is lost.");
        bool(r, "troll.lag", true, "Fake lag: now and then they are put back where they just were.");
        integer(r, "troll.vanish-seconds", 8, 1, 30, "How long their things are potatoes.");
        integer(r, "troll.lag-seconds", 10, 2, 60, "How long fake lag lasts.");
        integer(r, "troll.cooldown-seconds", 3, 0, 3600, "Seconds before the same player can be pranked again.");

        module(r, "sounds", "Own sounds", "Make the sounds of the game yourself, such as your own oink: /sounds.");
        bool(r, "sounds.required", false, "Players who do not want the sounds can not play here.");
        bool(r, "sounds.anyone", true, "Every player can record a sound with /sounds. Off: only operators.");
        integer(r, "sounds.record-seconds", 90, 20, 600, "Be the sounds: how long the drawn player has to record.");
        integer(r, "sounds.pause-seconds", 40, 5, 3600, "Be the sounds: how long the game runs at least before the next sound stops it.");
        r.define(SettingDefinition.string("sounds.address", "sounds", "", 300, null, "Web address of the sound pack. Only needed behind a proxy such as Velocity."));

        module(r, "login", "Password login", "/register <password> the first time, then /login <password> at every join.");
        bool(r, "login.everyone", true, "Also asks players whose Minecraft or Xbox account was checked already.");
        integer(r, "login.seconds", 120, 20, 900, "Seconds to log in after joining.");
        integer(r, "login.min-length", 6, 4, 32, "Shortest password.");
        integer(r, "login.tries", 5, 2, 20, "Wrong passwords before the name has to wait, each time longer.");
        bool(r, "login.code-for-known", false, "Who played here before needs a code from the owner for a first password.");
        bool(r, "login.blindness", true, "Players see only darkness around them until they have logged in.");

        r.register(new ModuleDefinition("skins", "Skins", "With online mode off, players get the skin of the Minecraft account with their name.", ModuleSide.MINECRAFT, true, "gameplay.skins.enabled"));

        module(r, "oldcombat", "Old combat", "Fighting as in Minecraft 1.8: weapons are ready at once, so fast clicking counts.");
        bool(r, "oldcombat.sweeping", false, "Swords also hurt everyone beside the target, as in newer versions.");
        bool(r, "oldcombat.damage", true, "Swords and axes hit as hard as in 1.8. Off: today's damage, which makes axes very strong.");
        bool(r, "oldcombat.knockback", true, "Players are knocked back as in 1.8, further by a sprinting hit (w-tap to get it again).");
        bool(r, "oldcombat.crits", true, "Falling hits are critical also while sprinting.");
        bool(r, "oldcombat.sword-blocking", true, "Holding right click with a sword halves the hits you take (the sword does not visibly move).");
        bool(r, "oldcombat.projectile-knockback", true, "Fishing hooks, snowballs and eggs push players.");
        bool(r, "oldcombat.regen", true, "A full stomach heals half a heart every 4 seconds, without the quick healing of today.");
        bool(r, "oldcombat.golden-apples", true, "The enchanted golden apple works as in 1.8.");
        bool(r, "oldcombat.no-offhand", true, "No second hand and no shields.");

        r.register(new ModuleDefinition("mainrules", "Keep inventory, Nether and End", "What you keep when you die, and whether the Nether and the End are open.", ModuleSide.MINECRAFT, true,
                "gameplay.mainrules.enabled"));
        bool(r, "mainrules.keep-inventory", false, "Keep inventory: players keep their items and XP when they die. Counts for every world but Manhunt; also /keepinventory.");
        bool(r, "mainrules.nether", true, "The Nether is open. Off: nobody gets in, and who is there is brought out; also /nether.");
        bool(r, "mainrules.end", true, "The End is open. Off: nobody gets in, and who is there is brought out; also /end.");

        module(r, "unlocks", "Gear unlocks by day", "Better gear unlocks day by day, so nobody races ahead: /unlocks.");
        for (com.mcserver.discordbot.game.unlock.Unlocks.Stage s : com.mcserver.discordbot.game.unlock.Unlocks.Stage.values()) {
            integer(r, s.key(), s.usual, 0, 365, s.label + ": the day it unlocks (1 = from the start, 0 = never).");
            integer(r, s.minutesKey(), 0, 0, com.mcserver.discordbot.game.unlock.Unlocks.MOST_MINUTES, s.label + ": unlocks after this many minutes instead (0 = the day above counts).");
        }
        bool(r, "unlocks.minecraft-days", false, "Count days of Minecraft (20 minutes each, only while the server runs) instead of real days.");

        module(r, "gearlimits", "Gear limits", "The best armor and tools of the server, and how strong enchantments may be.");
        r.define(SettingDefinition.string("gearlimits.armor", "gearlimits", "netherite", 9, null, "The best armor: iron, diamond or netherite (no limit)."));
        r.define(SettingDefinition.string("gearlimits.tools", "gearlimits", "netherite", 9, null, "The best tools and weapons: iron, diamond or netherite (no limit)."));
        for (com.mcserver.discordbot.game.unlock.GearLimits.Enchant e : com.mcserver.discordbot.game.unlock.GearLimits.ENCHANTS) {
            integer(r, e.key(), e.max(), 0, e.max(), e.label() + ": the highest level (0 = not allowed).");
        }

        module(r, "orders", "Buy orders", "Players say what they want to buy and for how much, others deliver it: /order.");
        integer(r, "orders.max-per-player", 5, 1, 100, "Open orders one player can have.");
        r.requires("orders", "economy");

        module(r, "veinminer", "Vein miner", "Sneak and break one ore or one log of a tree, and the whole vein or tree comes with it.");
        bool(r, "veinminer.ores", true, "Ore veins, with a pickaxe.");
        bool(r, "veinminer.trees", true, "Grown trees, with an axe. Logs of buildings stay.");
        bool(r, "veinminer.replant", true, "A sapling is planted where the tree stood.");
        integer(r, "veinminer.max-blocks", 160, 2, 256, "Most blocks broken at once.");
    }

    private static void module(ModuleRegistry r, String id, String name, String description) {
        r.register(new ModuleDefinition(id, name, description, ModuleSide.MINECRAFT, false, "gameplay." + id + ".enabled"));
    }

    private static void integer(ModuleRegistry r, String key, long def, long min, long max, String description) {
        r.define(SettingDefinition.integer(key, key.substring(0, key.indexOf('.')), def, min, max, null, description));
    }

    private static void bool(ModuleRegistry r, String key, boolean def, String description) {
        r.define(SettingDefinition.bool(key, key.substring(0, key.indexOf('.')), def, null, description));
    }
}
