package com.mcserver.discordbot.game.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class JoinNotesTest {

    @Test
    void severalNotesBecomeOneLineAndNoneSaysNothing() {
        assertNull(JoinNotes.line(List.of()));
        assertEquals("one", JoinNotes.line(List.of("one")));
        assertEquals("one §8|§7 two §8|§7 three", JoinNotes.line(List.of("one", "two", "three", "four")));
    }
}
