package com.mcserver.discordbot.game.arena;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class DuelTest {

    private static final Set<String> ENCHANTMENTS = Set.of("protection", "blast_protection", "feather_falling", "unbreaking", "mending", "sharpness", "sweeping", "sweeping_edge",
            "knockback", "fire_aspect", "efficiency", "power", "infinity", "piercing");

    private static int count(DuelKit kit, boolean old, String item) {
        return kit.items(old).stream().filter(i -> i.item().equals(item)).mapToInt(DuelKit.Item::count).sum();
    }

    @Test
    void everyKitIsMadeOfThingsThatExistAndFitsIntoTheInventory() {
        for (DuelKit kit : DuelKit.values()) {
            for (boolean old : new boolean[] {true, false}) {
                Set<String> slots = new HashSet<>();
                int anywhere = 0;
                for (DuelKit.Item i : kit.items(old)) {
                    if (!i.item().contains(":")) {
                        Material m = Material.matchMaterial(i.item());
                        assertNotNull(m, kit + " " + i.item());
                        assertTrue(i.count() <= m.getMaxStackSize(), kit + " " + i.item());
                    }
                    assertTrue(ENCHANTMENTS.containsAll(i.enchantments().keySet()), kit + " " + i.enchantments());
                    if (i.slot().equals("+")) anywhere++;
                    else assertTrue(slots.add(i.slot()), kit + " has two things in slot " + i.slot());
                }
                assertTrue(anywhere <= 27, kit.id());
            }
        }
    }

    @Test
    void kitsHaveWhatTheyAreAbout() {
        assertEquals(128, count(DuelKit.CRYSTAL, false, "end_crystal"));
        assertEquals(8, count(DuelKit.CRYSTAL, false, "totem_of_undying"));
        assertEquals(10, count(DuelKit.UHC, false, "golden_apple"));
        assertEquals(2, count(DuelKit.UHC, false, "lava_bucket"));
        assertTrue(DuelKit.AXE.items(false).stream().anyMatch(i -> i.slot().equals("off") && i.item().equals("shield")));
        assertEquals(16, count(DuelKit.POTION, true, "ender_pearl"));
        assertEquals(0, count(DuelKit.POTION, false, "ender_pearl"));
        assertTrue(DuelKit.SUMO.items(true).isEmpty());
        assertFalse(DuelKit.UHC.heals);
    }

    @Test
    void theWayOfFightingIsOnlyAskedWhereBothMakeSense() {
        for (DuelKit k : List.of(DuelKit.CRYSTAL, DuelKit.AXE, DuelKit.UHC)) assertEquals(DuelKit.Style.MODERN, k.style);
        assertEquals(DuelKit.Style.OLD, DuelKit.SUMO.style);
        for (DuelKit k : List.of(DuelKit.SWORD, DuelKit.CLASSIC, DuelKit.BOW)) assertEquals(DuelKit.Style.ASK, k.style);
    }

    @Test
    void theGroundIsClosedOnAllSides() {
        for (DuelKit.Ground kind : List.of(DuelKit.Ground.FIELD, DuelKit.Ground.COVER, DuelKit.Ground.LAND)) {
            DuelGround g = new DuelGround(kind, 300, 64, -300, 1);
            Region r = g.region();
            for (int x = r.x1(); x <= r.x2(); x++) {
                for (int y = r.y1(); y <= r.y2(); y++) {
                    for (int z = r.z1(); z <= r.z2(); z++) {
                        String what = g.at(x, y, z);
                        assertNotNull(Material.matchMaterial(what), what);
                        boolean edge = x == r.x1() || x == r.x2() || y == r.y1() || y == r.y2() || z == r.z1() || z == r.z2();
                        if (edge) {
                            assertFalse(what.equals("AIR"), kind + " has a hole");
                            assertFalse(g.open(x, y, z), "the edge can't be changed");
                        }
                    }
                }
            }
            Arena a = new Arena(1, "x", GameKind.DUEL);
            g.setUp(a, "w");
            assertTrue(a.missing().isEmpty(), a.missing().toString());
            for (var at : a.spawns) {
                assertEquals("AIR", g.at((int) Math.floor(at.x()), (int) at.y(), (int) Math.floor(at.z())));
                assertEquals("AIR", g.at((int) Math.floor(at.x()), (int) at.y() + 1, (int) Math.floor(at.z())));
                assertFalse(g.at((int) Math.floor(at.x()), (int) at.y() - 1, (int) Math.floor(at.z())).equals("AIR"));
            }
        }
        assertFalse(new DuelGround(DuelKit.Ground.FIELD, 0, 64, 0, 0).open(0, 66, 0), "only LAND is for building");
        assertTrue(new DuelGround(DuelKit.Ground.LAND, 0, 64, 0, 0).open(0, 66, 0));
    }

    @Test
    void theFirstScreenHasEveryKitAndTheSecondLeadsToAFight() {
        DuelScreen main = DuelScreen.main(true, true, true, true, Map.of("sword", 1), null, null);
        assertEquals(DuelKit.values().length + 3, main.options().size());
        assertEquals(2, main.columns());
        assertEquals("Sword (1 waiting)", main.options().get(0).name());
        assertEquals("pick sword", main.options().get(0).command());
        assertTrue(DuelScreen.main(false, false, false, false, Map.of(), null, null).options().isEmpty());

        DuelScreen crystal = DuelScreen.opponents("crystal", "Crystal", false, false, null, 0, List.of("Ann"), null);
        assertEquals(List.of("queue crystal modern", "challenge crystal modern Ann"), crystal.options().stream().map(DuelScreen.Option::command).toList());
        DuelScreen sword = DuelScreen.opponents("sword", "Sword", true, true, null, 1, List.of(), null);
        assertEquals("pick sword modern", sword.options().get(0).command());
        assertEquals("queue sword old", sword.options().get(1).command());
        for (DuelScreen s : List.of(main, crystal, sword)) for (DuelScreen.Option o : s.options()) assertFalse(o.name().contains("§"), o.name());
    }

    @Test
    void gamesSayHowManyPlayAndWait() {
        assertEquals("Spleef", MinigamesScreen.label("Spleef", 0, 0));
        assertEquals("Spleef (2 playing, 1 waiting)", MinigamesScreen.label("Spleef", 2, 1));
        assertEquals("Spleef (1 waiting)", MinigamesScreen.label("Spleef", 0, 1));
    }
}
