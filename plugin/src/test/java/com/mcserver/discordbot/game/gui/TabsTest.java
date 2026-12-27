package com.mcserver.discordbot.game.gui;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabsTest {

    @Test
    void itemsStandSymmetricallyInsideTheFrame() {
        for (int n = 1; n <= 21; n++) {
            int[] slots = Tabs.centred(n);
            assertEquals(n, Arrays.stream(slots).distinct().count(), n + " places");
            for (int slot : slots) {
                assertTrue(slot >= 18 && slot < 45 && slot % 9 != 0 && slot % 9 != 8, n + ": " + slot);
                int mirrored = slot / 9 * 9 + 8 - slot % 9;
                assertTrue(Arrays.stream(slots).anyMatch(s -> s == mirrored), n + ": " + slot + " has nothing on the other side");
            }
        }
        assertArrayEquals(new int[] {31}, Tabs.centred(1));
    }

    @Test
    void itemsAreFoundWhereOneLooks() {
        assertEquals(ItemGroup.GEAR, ItemGroup.of("NETHERITE_SWORD", false));
        assertEquals(ItemGroup.GEAR, ItemGroup.of("ELYTRA", false));
        assertEquals(ItemGroup.COMBAT, ItemGroup.of("END_CRYSTAL", false));
        assertEquals(ItemGroup.FOOD, ItemGroup.of("COOKED_BEEF", true));
        assertEquals(ItemGroup.MATERIALS, ItemGroup.of("DIAMOND", false));
        assertEquals(ItemGroup.MATERIALS, ItemGroup.of("DEEPSLATE_REDSTONE_ORE", false));
        assertEquals(ItemGroup.WOOD, ItemGroup.of("DARK_OAK_STAIRS", false));
        assertEquals(ItemGroup.STONE, ItemGroup.of("RED_SANDSTONE", false));
        assertEquals(ItemGroup.COLOURS, ItemGroup.of("LIGHT_BLUE_CONCRETE_POWDER", false));
        assertEquals(ItemGroup.NATURE, ItemGroup.of("OAK_LEAVES", false));
        assertEquals(ItemGroup.NATURE, ItemGroup.of("RED_SAND", false));
        assertEquals(ItemGroup.OTHER, ItemGroup.of("HOPPER", false));
    }

    @Test
    void aSearchNeedsEveryWordAndPutsTheExactNameFirst() {
        List<String> all = List.of("DIAMOND_SWORD", "DIAMOND", "RED_BED");
        assertEquals(List.of("DIAMOND", "DIAMOND_SWORD"), ItemPicker.find(all, " diamond "));
        assertEquals(List.of("DIAMOND_SWORD"), ItemPicker.find(all, "sword diamond"));
        assertEquals(List.of(), ItemPicker.find(all, " "));
    }
}
