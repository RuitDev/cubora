package com.mcserver.discordbot.game.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OldCombatRulesTest {

    @org.junit.jupiter.api.Test
    void knocksBackAsItDid() {
        // Standing still, attacker to the west: pushed east and up.
        double[] plain = OldCombatRules.knockback(0, 0, 0, -3, 0, 0, -90, 0);
        assertEquals(0.4, plain[0], 0.001);
        assertEquals(0.4, plain[1], 0.001);
        double[] sprint = OldCombatRules.knockback(0, 0, 0, -3, 0, 1, -90, 0);
        assertEquals(0.9, sprint[0], 0.001);
        assertEquals(0.5, sprint[1], 0.001);
        assertEquals(1.0, OldCombatRules.sharpness(2), 0.001);
        assertEquals(4.5, OldCombatRules.blocked(8), 0.001);
    }

    @Test
    void weaponsHitAsTheyDidBefore() {
        assertEquals(8.0, 7 * OldCombatRules.times("DIAMOND_SWORD"), 0.001);
        assertEquals(6.0, 9 * OldCombatRules.times("IRON_AXE"), 0.001);
        for (String same : new String[] {"AIR", "STICK", "DIAMOND_PICKAXE", "TRIDENT", "ODD_SWORD"}) assertEquals(1, OldCombatRules.times(same), same);
    }

    @Test
    void onlySpearsKeepTheirPace() {
        assertTrue(OldCombatRules.keepsPace("IRON_SPEAR"));
        for (String faster : new String[] {"IRON_SWORD", "AIR", "TRIDENT", ""}) assertFalse(OldCombatRules.keepsPace(faster), faster);
    }
}
