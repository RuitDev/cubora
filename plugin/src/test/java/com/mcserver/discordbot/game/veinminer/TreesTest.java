package com.mcserver.discordbot.game.veinminer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreesTest {

    @Test
    void woodThatGrewIsALog() {
        for (String log : new String[]{"OAK_LOG", "PALE_OAK_LOG", "CRIMSON_STEM"}) assertTrue(Trees.isLog(log), log);
        for (String other : new String[]{"STRIPPED_OAK_LOG", "OAK_WOOD", "MUSHROOM_STEM", "STONE"}) assertFalse(Trees.isLog(other), other);
    }

    @Test
    void everyTreeGetsItsOwnSapling() {
        assertEquals("OAK_SAPLING", Trees.sapling("OAK_LOG"));
        assertEquals("DARK_OAK_SAPLING", Trees.sapling("DARK_OAK_LOG"));
        assertEquals("MANGROVE_PROPAGULE", Trees.sapling("MANGROVE_LOG"));
        assertEquals("WARPED_FUNGUS", Trees.sapling("WARPED_STEM"));
        assertNull(Trees.sapling("STONE"));
    }

    @Test
    void thickTrunksGetFourSaplings() {
        assertEquals(1, Trees.saplings("OAK_LOG", 1));
        assertEquals(4, Trees.saplings("JUNGLE_LOG", 4));
        assertEquals(1, Trees.saplings("MANGROVE_LOG", 3));
        assertEquals(0, Trees.saplings("OAK_LOG", 0));
    }
}
