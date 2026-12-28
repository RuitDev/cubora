package com.mcserver.discordbot.game.scene;

import com.mcserver.discordbot.game.hub.HubCanvas;

import java.util.ArrayList;
import java.util.List;

/** A finished map: its blocks and the places the game needs. 0, 0, 0 is the middle of the floor. Pure. */
public final class GameMap {

    /** Feet of a player, in the middle of a block, and the way they look. */
    public record Spot(double x, double y, double z, float yaw) { }

    /** A box of whole blocks, corners included. */
    public record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
        public boolean has(int x, int y, int z) {
            return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }
    }

    public interface Place {
        boolean test(int x, int y, int z);
    }

    public final HubCanvas blocks;
    public final List<Spot> spawns = new ArrayList<>();
    /** Team games: where each team starts, and the place its flag stands at. */
    public final List<Spot> red = new ArrayList<>();
    public final List<Spot> blue = new ArrayList<>();
    public int[] redFlag;
    public int[] blueFlag;
    /** Where players may be; leaving it is losing. */
    public Box box;
    /** Below this height a player has fallen, or null. */
    public Double out;
    /** The block a breakable floor is made of, or null. */
    public String floor;
    /** Where players may dig and build. */
    public Place open = (x, y, z) -> false;
    /** Lobbies: where the figures stand, best places first. */
    public final List<Spot> figures = new ArrayList<>();
    /** A course: the jumps in order, how many of them lie between two checkpoints, and the last one is the finish. */
    public final List<int[]> path = new ArrayList<>();

    GameMap(HubCanvas blocks) {
        this.blocks = blocks;
    }

    /** The way from one place to another, as Minecraft counts it. */
    static float yaw(double fromX, double fromZ, double toX, double toZ) {
        return (float) Math.toDegrees(Math.atan2(fromX - toX, toZ - fromZ));
    }
}
