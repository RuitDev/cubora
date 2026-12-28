package com.mcserver.discordbot.game.unlock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UnlocksTest {

    @Test
    void onlyGearIsLocked() {
        assertEquals(Unlocks.Stage.DIAMOND, Unlocks.of("DIAMOND_PICKAXE"));
        assertEquals(Unlocks.Stage.NETHERITE, Unlocks.of("NETHERITE_BOOTS"));
        assertEquals(Unlocks.Stage.IRON, Unlocks.of("IRON_AXE"));
        assertEquals(Unlocks.Stage.ELYTRA, Unlocks.of("ELYTRA"));
        for (String free : new String[] {"DIAMOND", "IRON_INGOT", "DIAMOND_ORE", "IRON_DOOR", "GOLDEN_SWORD", "DIAMOND_HORSE_ARMOR", "NETHERITE_INGOT"}) assertNull(Unlocks.of(free), free);
    }

    @Test
    void daysBeginAtOneAndZeroNeverUnlocks() {
        assertEquals(1, Unlocks.day(-5, 100));
        assertEquals(1, Unlocks.day(99, 100));
        assertEquals(2, Unlocks.day(100, 100));
        assertEquals(0, Unlocks.wait(1, 0, 100, 5));
        assertEquals(200, Unlocks.wait(3, 0, 100, 5));
        assertEquals(-1, Unlocks.wait(0, 0, 100, 5));
    }

    @Test
    void minutesCountInsteadOfTheDay() {
        assertEquals(50, Unlocks.wait(1, 10, 100, 5));
        assertEquals(50, Unlocks.wait(9, 10, 100, 5));
        assertEquals(-1, Unlocks.wait(0, 10, 100, 5), "locked for good stays locked");
    }
}
