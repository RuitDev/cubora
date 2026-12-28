package com.mcserver.discordbot.game.unlock;

import com.mcserver.discordbot.game.unlock.GearLimits.Tier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GearLimitsTest {

    @Test
    void onlyBetterGearThanTheLimitIsRefused() {
        assertEquals("armor", GearLimits.broken("NETHERITE_HELMET", Tier.DIAMOND, Tier.NETHERITE));
        assertEquals("tools", GearLimits.broken("DIAMOND_SWORD", Tier.NETHERITE, Tier.IRON));
        assertNull(GearLimits.broken("DIAMOND_CHESTPLATE", Tier.DIAMOND, Tier.IRON));
        for (String free : new String[] {"LEATHER_BOOTS", "GOLDEN_AXE", "TURTLE_HELMET", "ELYTRA", "NETHERITE_INGOT", "DIAMOND_BLOCK"}) assertNull(GearLimits.broken(free, Tier.IRON, Tier.IRON), free);
    }

    @Test
    void anUnknownWordIsNoLimit() {
        assertEquals(Tier.DIAMOND, Tier.find(" Diamond "));
        assertEquals(Tier.NETHERITE, Tier.find("gold"));
    }

    @Test
    void enchantmentsGoDownToTheLimit() {
        var sharpness = GearLimits.find("sharpness");
        assertEquals(3, GearLimits.allowed(sharpness, 5, 3));
        assertEquals(2, GearLimits.allowed(sharpness, 2, 3));
        assertEquals(0, GearLimits.allowed(sharpness, 1, 0));
        assertEquals(10, GearLimits.allowed(sharpness, 10, 5), "without a limit a special item stays as it is");
        assertNull(GearLimits.find("aqua_affinity"));
    }
}
