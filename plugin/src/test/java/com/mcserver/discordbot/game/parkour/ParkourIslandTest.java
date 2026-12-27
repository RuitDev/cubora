package com.mcserver.discordbot.game.parkour;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class ParkourIslandTest {

    @Test
    void thereIsRoomToStandAndToRun() {
        var blocks = ParkourIsland.blocks();
        blocks.values().forEach(b -> assertNotNull(Material.matchMaterial(b), b));
        for (int z = 0; z <= ParkourIsland.RADIUS; z++) {
            assertTrue(blocks.containsKey(new ParkourIsland.Spot(0, 0, z)));
            for (int y = 1; y <= 4; y++) assertFalse(blocks.containsKey(new ParkourIsland.Spot(0, y, z)));
        }
        assertEquals("GOLD_BLOCK", blocks.get(new ParkourIsland.Spot(0, 0, ParkourIsland.RADIUS)));
    }

    @Test
    void everyIslandHasItsOwnPlace() {
        Set<Integer> places = new HashSet<>();
        for (int lane = 0; lane < 50; lane++) assertTrue(places.add(ParkourIsland.x(lane)));
        assertEquals(0, ParkourIsland.x(0));
    }
}
