package com.mcserver.discordbot.game.oneblock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhasesTest {

    @Test
    void phasesCanBeShorterOrLonger() {
        Phases.Phase second = Phases.ALL.get(1);
        for (int percent : new int[] {10, 33, 50, 100, 170, 1000}) {
            int from = Phases.breaks(second, percent);
            assertSame(second, Phases.at(Phases.scaled(from, percent)), percent + "%");
            assertSame(Phases.ALL.get(0), Phases.at(Phases.scaled(from - 1, percent)), percent + "%");
        }
        assertEquals(second.from(), Phases.breaks(second, 100));
        assertEquals(2 * second.from(), Phases.breaks(second, 200));
    }

    @Test
    void theEndComesLast() {
        for (int i = 1; i < Phases.ALL.size(); i++) assertTrue(Phases.ALL.get(i).from() > Phases.ALL.get(i - 1).from());
        assertEquals("The End", Phases.at(Phases.END).name());
        assertNull(Phases.next(Phases.END));
    }

    @Test
    void noBlockFallsAndEveryOneIsABlock() {
        for (Phases.Phase p : Phases.ALL) for (org.bukkit.Material m : p.blocks()) assertFalse(m.name().equals("SAND") || m.name().equals("GRAVEL") || m.name().endsWith("_POWDER") || m.name().contains("SAPLING"), p.name() + " " + m);
    }
}
