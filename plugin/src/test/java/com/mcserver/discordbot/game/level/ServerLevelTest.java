package com.mcserver.discordbot.game.level;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerLevelTest {

    @Test
    void everyLevelStartsWhereTheOneBeforeEnds() {
        assertEquals(1, ServerLevel.level(0));
        for (int n = 2; n < 300; n++) {
            assertEquals(n, ServerLevel.level(ServerLevel.start(n)));
            assertEquals(n - 1, ServerLevel.level(ServerLevel.start(n) - 1));
            assertTrue(ServerLevel.start(n + 1) - ServerLevel.start(n) > ServerLevel.start(n) - ServerLevel.start(n - 1), "each one takes longer");
        }
    }

    @Test
    void ranksFollowTheLevel() {
        ServerLevel.Rank before = null;
        for (ServerLevel.Rank rank : ServerLevel.Rank.values()) {
            assertEquals(rank, ServerLevel.rank(rank.level));
            if (before != null) {
                assertEquals(before, ServerLevel.rank(rank.level - 1));
                assertEquals(rank, ServerLevel.next(before));
            }
            before = rank;
        }
        assertNull(ServerLevel.next(before));
    }
}
