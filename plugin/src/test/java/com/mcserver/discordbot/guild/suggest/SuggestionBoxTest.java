package com.mcserver.discordbot.guild.suggest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SuggestionBoxTest {

    @Test
    void theThreadIsNamedAfterTheFirstLine() {
        assertEquals("#12 Add a shop", SuggestionBox.threadName(12, "Add a shop\nwith diamonds"));
        assertEquals("Add a shop", SuggestionBox.threadName(0, "Add a shop"));
        assertTrue(SuggestionBox.threadName(3, "x".repeat(500)).length() <= 60);
    }
}
