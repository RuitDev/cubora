package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;
import com.mcserver.discordbot.game.hub.JumpCourse;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MapsTest {

    private static boolean solid(GameMap m, int x, int y, int z) {
        String b = m.blocks.at(x, y, z);
        return b != null && (HubCanvas.full(b) || b.contains("barrier") || b.contains("slab") || b.contains("_wall") || b.contains("_fence")) && !b.equals("water") && !b.equals("lava");
    }

    private static boolean room(GameMap m, GameMap.Spot s) {
        int x = (int) Math.floor(s.x());
        int y = (int) Math.floor(s.y());
        int z = (int) Math.floor(s.z());
        return solid(m, x, y - 1, z) && m.blocks.at(x, y, z) == null && m.blocks.at(x, y + 1, z) == null;
    }

    private static List<GameMap> all() {
        List<GameMap> out = new ArrayList<>();
        for (Maps k : Maps.values()) for (Look l : Look.values()) out.add(k.draw(l, l.ordinal()));
        out.add(Lobbies.duels());
        out.add(Lobbies.parkour());
        out.add(Lobbies.chaos());
        for (CoursePlan c : CoursePlan.values()) out.add(c.draw());
        return out;
    }

    @Test
    void everyBlockIsInTheOldestVersion() {
        Set<String> names = new HashSet<>();
        for (GameMap m : all()) {
            HubCanvas c = m.blocks;
            for (int y = c.minY; y < c.minY + c.sizeY; y++) for (int z = c.minZ; z < c.minZ + c.sizeZ; z++) for (int x = c.minX; x < c.minX + c.sizeX; x++) if (c.at(x, y, z) != null) names.add(c.at(x, y, z).replaceAll("\\[.*", ""));
        }
        for (String n : names) assertNotNull(Material.getMaterial(n.toUpperCase()), n);
    }

    @Test
    void playersStartOnFirmGround() {
        for (GameMap m : all()) {
            List<GameMap.Spot> spots = new ArrayList<>(m.spawns);
            spots.addAll(m.red);
            spots.addAll(m.blue);
            spots.addAll(m.figures);
            for (GameMap.Spot s : spots) assertTrue(room(m, s), m.box + " " + s);
        }
    }

    /** Whoever walks, climbs or flies from the start stays inside the box. */
    @ParameterizedTest
    @EnumSource(value = Maps.class, names = {"FIELD", "COVER", "LAND", "RUINS", "RIVER"})
    void nobodyGetsOutOfTheWalls(Maps kind) {
        for (Look look : Look.values()) closed(kind.draw(look, look.ordinal()), kind == Maps.RIVER);
    }

    private static void closed(GameMap m, boolean teams) {
        GameMap.Spot s = teams ? m.red.get(0) : m.spawns.get(0);
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        todo.add(new int[] {(int) Math.floor(s.x()), (int) s.y(), (int) Math.floor(s.z())});
        while (!todo.isEmpty()) {
            int[] at = todo.poll();
            assertTrue(m.box.has(at[0], at[1], at[2]), "out at " + at[0] + " " + at[1] + " " + at[2]);
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                int[] to = {at[0] + d[0], at[1] + d[1], at[2] + d[2]};
                if (!solid(m, to[0], to[1], to[2]) && seen.add((to[0] + 500L) << 40 | (to[1] + 500L) << 20 | to[2] + 500L)) todo.add(to);
            }
        }
        for (GameMap.Spot other : teams ? m.blue : m.spawns) {
            assertTrue(seen.contains(((int) Math.floor(other.x()) + 500L) << 40 | ((int) other.y() + 500L) << 20 | (int) Math.floor(other.z()) + 500L), "not reachable: " + other);
        }
    }

    @Test
    void nobodyLeavesTheChaosArenaButThroughTheHole() {
        GameMap m = Lobbies.chaos();
        for (int y = 1; y < Lobbies.CHAOS_TOP; y++) assertNull(m.blocks.at(0, y, 0), "the way down at " + y);
        for (int x = -Lobbies.CHAOS_RADIUS; x <= Lobbies.CHAOS_RADIUS; x++) {
            for (int z = -Lobbies.CHAOS_RADIUS; z <= Lobbies.CHAOS_RADIUS; z++) {
                double far = Math.hypot(x, z);
                if (far > 3.3 && far <= Lobbies.CHAOS_RADIUS) assertNotNull(m.blocks.at(x, Lobbies.CHAOS_CEILING, z));
                if (far <= Lobbies.CHAOS_RADIUS) assertEquals("bedrock", m.blocks.at(x, m.box.y1(), z), x + " " + z);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(CoursePlan.class)
    void everyJumpCanBeMade(CoursePlan plan) {
        GameMap m = plan.draw();
        assertEquals(plan.jumps + 1, m.path.size());
        for (int i = 1; i < m.path.size(); i++) {
            int[] a = m.path.get(i - 1);
            int[] b = m.path.get(i);
            int up = b[1] - a[1];
            assertTrue(up <= 1 && up >= -1);
            double far = CoursePlan.gap(a, b[0], b[2], plan.checkpoint(i - 1), plan.checkpoint(i) || i == plan.jumps);
            assertTrue(far <= JumpCourse.reach(up) + 1e-9, plan + " jump " + i + ": " + far);
            for (int h = 1; h <= 3; h++) assertNull(m.blocks.at(b[0], b[1] + h, b[2]), plan + " step " + i);
            assertNotNull(m.blocks.at(b[0], b[1], b[2]));
        }
        assertEquals("gold_block", m.blocks.at(m.path.get(plan.jumps)[0], m.path.get(plan.jumps)[1], m.path.get(plan.jumps)[2]));
    }
}
