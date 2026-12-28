package com.mcserver.discordbot.game.troll;

import java.util.Locale;

/** What {@code /troll} can do. Each has its own switch, {@code troll.<word>}. None of them hurts, breaks or takes anything. */
public enum Prank {
    CREEPER(Mood.SCARY, "Creeper", "A hissing creeper chases them and blows up into confetti", "CREEPER_HEAD"),
    STARE(Mood.SCARY, "Double", "Somebody with their face stares at them, and is gone when they look", "PLAYER_HEAD"),
    GUARDIAN(Mood.SCARY, "Jump scare", "A ghost screams right into their face", "PRISMARINE_SHARD"),
    DOORS(Mood.SCARY, "Haunted doors", "Every door around them slams open and shut", "OAK_DOOR"),
    SOUND(Mood.SCARY, "Scary sound", "A scary sound behind their back", "NOTE_BLOCK"),
    CAVE(Mood.SCARY, "Cave noises", "Cave noises, again and again", "SOUL_LANTERN"),
    LIGHTNING(Mood.SCARY, "Lightning", "Lightning strikes beside them and hurts nothing", "LIGHTNING_ROD"),
    BOOM(Mood.SCARY, "Fake explosion", "An explosion that isn't one", "FIRE_CHARGE"),
    BAN(Mood.SCARY, "Fake kick", "\"You were kicked\", then \"just kidding\"", "BARRIER"),

    SHEEP(Mood.SILLY, "Rainbow sheep", "A rainbow sheep follows them wherever they go", "PINK_WOOL"),
    SWAP(Mood.SILLY, "Chicken swap", "They swap places with a chicken that has their name", "FEATHER"),
    FART(Mood.SILLY, "Farts", "Every time they crouch, everyone hears it", "BROWN_DYE"),
    SAY(Mood.SILLY, "Silly chat", "They write something silly in the chat", "WRITABLE_BOOK"),
    GIANT(Mood.SILLY, "Giant", "They are four times as big for a while", "IRON_BLOCK"),
    TINY(Mood.SILLY, "Tiny", "They are as small as a flower for a while", "DANDELION"),
    UPSIDEDOWN(Mood.SILLY, "Upside down", "Every animal and monster near them stands on its head", "SADDLE"),
    DRUNK(Mood.SILLY, "Dizzy", "Everything sways, and so do they", "PUFFERFISH"),
    CREDITS(Mood.SILLY, "The end", "The game is over: they get the credits", "DRAGON_EGG"),
    DEMO(Mood.SILLY, "Demo version", "Minecraft tells them that this is only the demo", "PAPER"),
    SONG(Mood.SILLY, "Little song", "A little song only they hear", "JUKEBOX"),
    CHICKENS(Mood.SILLY, "Chicken rain", "It rains chickens", "EGG"),
    SPIN(Mood.SILLY, "Spin around", "Their view spins round", "COMPASS"),

    ANVIL(Mood.CHAOS, "Anvils", "Anvils fall on their head and squash them flat", "ANVIL"),
    ROCKET(Mood.CHAOS, "Rocket", "They fly up into the sky and sail back down", "FIREWORK_ROCKET"),
    TNT(Mood.CHAOS, "TNT rain", "Lit TNT rains on them, full of confetti", "TNT"),
    HOLE(Mood.CHAOS, "Hole", "The ground under their feet is gone for a moment", "IRON_SHOVEL"),
    JAIL(Mood.CHAOS, "Jail", "Iron bars around them for a few seconds", "IRON_BARS"),
    DIAMONDS(Mood.CHAOS, "Fake diamonds", "Diamonds everywhere, gone as soon as they come close", "DIAMOND_ORE"),
    VANISH(Mood.CHAOS, "Potatoes", "Everything they carry turns into potatoes for a few seconds", "POISONOUS_POTATO"),
    LAG(Mood.CHAOS, "Fake lag", "Ten seconds of fake lag", "COBWEB");

    /** The groups of the menu. */
    public enum Mood {
        SCARY("Scary", "CREEPER_HEAD"),
        SILLY("Silly", "FEATHER"),
        CHAOS("Chaos", "TNT");

        private final String label;
        private final String icon;

        Mood(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }

        public String label() {
            return label;
        }

        public String icon() {
            return icon;
        }
    }

    private final Mood mood;
    private final String label;
    private final String description;
    private final String icon;

    Prank(Mood mood, String label, String description, String icon) {
        this.mood = mood;
        this.label = label;
        this.description = description;
        this.icon = icon;
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String key() {
        return "troll." + word();
    }

    public Mood mood() {
        return mood;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public String icon() {
        return icon;
    }

    public static Prank find(String word) {
        for (Prank p : values()) if (p.word().equalsIgnoreCase(word)) return p;
        return null;
    }
}
