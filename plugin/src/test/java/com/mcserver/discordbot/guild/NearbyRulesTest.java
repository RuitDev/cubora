package com.mcserver.discordbot.guild;

import com.mcserver.discordbot.guild.voice.NearbyRules;
import com.mcserver.discordbot.guild.voice.NearbyRules.Spot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class NearbyRulesTest {

    private static Spot at(String who, String world, double x, String room) {
        return new Spot(who, world, x, 64, 0, room);
    }

    @Test
    void groupsAreChainsInOneWorld() {
        assertEquals(List.of(Set.of("a", "b", "c")), NearbyRules.groups(List.of(at("a", "w", 0, null), at("b", "w", 30, null),
                at("c", "w", 60, null), at("d", "w", 200, null), at("e", "nether", 0, null)), 32));
    }

    @Test
    void whoAlreadyTalksMayDriftALittle() {
        assertEquals(1, NearbyRules.groups(List.of(at("a", "w", 0, "1"), at("b", "w", 38, "1")), 32).size());
        assertEquals(0, NearbyRules.groups(List.of(at("a", "w", 0, null), at("b", "w", 38, null)), 32).size());
        assertEquals(0, NearbyRules.groups(List.of(at("a", "w", 0, "1"), at("b", "w", 41, "1")), 32).size());
    }

    @Test
    void groupsKeepTheirRoomAndNewOnesGetAnEmptyOne() {
        var plan = NearbyRules.plan(List.of(at("a", "w", 0, "1"), at("b", "w", 5, "1"), at("c", "w", 9, null),
                at("d", "w", 900, null), at("e", "w", 905, null), at("f", "w", 5000, "1")), List.of("1", "2"), 32);
        assertEquals("1", plan.roomOf("c"));
        assertEquals("2", plan.roomOf("d"));
        assertNull(plan.roomOf("f"), "alone goes back to the lobby");
        assertTrue(plan.without().isEmpty());
    }

    @Test
    void aSplitGroupNeedsAnotherRoom() {
        var plan = NearbyRules.plan(List.of(at("a", "w", 0, "1"), at("b", "w", 5, "1"), at("c", "w", 900, "1"), at("d", "w", 905, "1")),
                List.of("1"), 32);
        assertEquals(1, plan.without().size());
        assertEquals(1, plan.inRoom().size());
    }
}
