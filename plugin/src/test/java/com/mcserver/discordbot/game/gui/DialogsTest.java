package com.mcserver.discordbot.game.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogsTest {

    @Test
    void readsWhatWasTypedIntoAForm() {
        assertEquals(List.of("64", "2.50"), Dialogs.answers("64" + Dialogs.BETWEEN + " 2.50 ", 2));
        assertEquals(List.of("", ""), Dialogs.answers("", 2));
        assertEquals(List.of("say \"hi\" \\o/"), Dialogs.answers("say \\\"hi\\\" \\\\o/", 1));
        assertEquals(List.of("a", "b"), Dialogs.answers("a" + Dialogs.BETWEEN + "b" + Dialogs.BETWEEN + "c", 2));
    }

    @Test
    void comparesVersions() {
        assertTrue(Sprites.atLeast("26.3", 1, 21, 9));
        assertTrue(Sprites.atLeast("1.21.11", 1, 21, 9));
        assertFalse(Sprites.atLeast("1.21", 1, 21, 6));
        assertFalse(Sprites.atLeast("1.20.1", 1, 21, 6));
    }

    @Test
    void knowsPicturesOfItems() {
        assertEquals("item/bell", Sprites.paths().get("bell"));
        assertEquals("item/compass_00", Sprites.paths().get("compass"));
        assertTrue(Sprites.paths().get("grass_block").startsWith("block/"));
    }
}
