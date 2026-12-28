package com.mcserver.discordbot.game.loadout;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LoadoutsTest {

    @Test
    void nothingIsLostOrDoubledWhenAKitIsSorted() {
        String[] have = new String[Loadouts.SLOTS];
        have[0] = "sword#0";
        have[1] = "bow#0";
        have[2] = "apple#0";
        // The bow goes where the sword was; an item the kit no longer has is left out.
        int[] from = Loadouts.arrange(have, Map.of(0, "bow#0", 5, "sword#0", 7, "shield#0"));
        assertEquals(1, from[0]);
        assertEquals(0, from[5]);
        assertEquals(2, from[2]);
        assertEquals(List.of(0, 1, 2), Arrays.stream(from).filter(i -> i >= 0).sorted().boxed().toList());

        String[] full = new String[Loadouts.SLOTS];
        for (int i = 0; i < full.length; i++) full[i] = "i" + i;
        int[] all = Loadouts.arrange(full, Map.of(0, "i36", 3, "i9"));
        assertEquals(full.length, Arrays.stream(all).distinct().count());
        assertTrue(Arrays.stream(all).noneMatch(i -> i < 0));
    }

    @Test
    void anOrderSurvivesSaving() {
        Map<Integer, String> layout = Map.of(0, "a#0", 12, "b#1", 36, "c#0");
        assertEquals(layout, Loadouts.parse(Loadouts.write(layout)));
        assertTrue(Loadouts.parse("x=1;;900=a;=").isEmpty());
    }

    @Test
    void savedDataTravelsAndWhatIsUnknownStaysOut() {
        var data = new PlayerDataCommand.Data(Map.of("own", "1"), List.of("sounds"));
        var back = PlayerDataCommand.Data.read(data.write("Ann"));
        assertEquals(data.saves(), back.saves());
        assertNull(PlayerDataCommand.Data.read("{}"));
        assertNull(PlayerDataCommand.Data.read("nonsense"));
        var odd = PlayerDataCommand.Data.read("{\"version\":1,\"saves\":{\"op\":\"1\",\"own\":\"1\"},\"off\":[\"admin\"]}");
        assertEquals(Map.of("own", "1"), odd.saves());
        assertTrue(odd.off().isEmpty());
    }
}
