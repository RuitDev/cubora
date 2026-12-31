package com.mcserver.discordbot.game.mode;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartRecipeTest {

    @Test
    void emptyEdgesAreLeftOut() {
        List<String> cross = HeartRecipe.parse(HeartRecipe.STAR, n -> true);
        assertArrayEquals(new String[] {" b ", "def", " h "}, HeartRecipe.shape(cross));
        List<String> one = HeartRecipe.parse(HeartRecipe.with(HeartRecipe.parse("", n -> true), 8, "NETHER_STAR"), n -> true);
        assertArrayEquals(new String[] {"i"}, HeartRecipe.shape(one));
        assertEquals(9, HeartRecipe.parse(HeartRecipe.TOTEMS, n -> true).stream().filter(n -> !n.isEmpty()).count());
    }

    @Test
    void whatIsNoItemLeavesItsPlaceEmpty() {
        assertTrue(HeartRecipe.empty(HeartRecipe.parse("nonsense, ,x", n -> false)));
        assertEquals(0, HeartRecipe.shape(HeartRecipe.parse("", n -> true)).length);
    }
}
