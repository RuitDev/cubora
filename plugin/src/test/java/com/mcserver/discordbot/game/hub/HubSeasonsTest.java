package com.mcserver.discordbot.game.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class HubSeasonsTest {

    @Test
    void theSettingAndTheDateChooseTheSeason() {
        LocalDate january = LocalDate.of(2027, 1, 5);
        assertEquals(HubSeasons.Season.WINTER, HubSeasons.of("auto", january));
        assertEquals(HubSeasons.Season.AUTUMN, HubSeasons.of("auto", LocalDate.of(2027, 10, 1)));
        assertEquals(HubSeasons.Season.SUMMER, HubSeasons.of("Summer", january));
        assertNull(HubSeasons.of("off", january));
    }

    @Test
    void decorationsCanBeTakenAwayAgain() {
        HubPlan plan = HubPlan.make();
        var all = HubSeasons.all(plan);
        for (HubSeasons.Season season : HubSeasons.Season.values()) {
            var some = HubSeasons.decorations(plan, season);
            assertTrue(!some.isEmpty() && all.keySet().containsAll(some.keySet()), season.name());
        }
        all.forEach((spot, may) -> {
            String base = plan.at(spot.x(), spot.y(), spot.z());
            assertEquals(base == null ? "air" : base, may.get(0));
        });
    }

    @Test
    void choicesAreInsideTheFrameAndApart() {
        for (int n = 1; n <= HubChoice.PER_LINE; n++) {
            int[] columns = HubChoice.columns(n);
            assertEquals(n, columns.length);
            for (int i = 0; i < n; i++) assertEquals(8 - columns[i], columns[n - 1 - i], "the same on both sides");
        }
        for (int lines = 1; lines <= HubChoice.LINES; lines++) assertTrue(HubChoice.row(lines - 1, lines) < HubChoice.rows(lines) - 1);
    }
}
