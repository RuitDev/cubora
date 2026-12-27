package com.mcserver.discordbot.game.gui;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayoutTest {

    @Test
    void entriesStandInsideTheFrameAndCentred() {
        assertArrayEquals(new int[]{13}, Layout.slots(1));
        assertArrayEquals(new int[]{10, 12, 14, 16}, Layout.slots(4));
        for (int n = 1; n <= Layout.PER_SCREEN; n++) {
            int[] slots = Layout.slots(n);
            assertEquals(n, Arrays.stream(slots).distinct().count());
            int bottom = (Layout.rows(n) - 1) * 9;
            for (int slot : slots) assertTrue(slot > 8 && slot < bottom && slot % 9 != 0 && slot % 9 != 8, "slot " + slot + " of " + n);
        }
    }

    @Test
    void jsonEscapesText() {
        assertEquals("{\"a\":[\"\\\"x\\\"\\n\",true,2]}", Json.write(java.util.Map.of("a", java.util.List.of("\"x\"\n", true, 2))));
    }
}
