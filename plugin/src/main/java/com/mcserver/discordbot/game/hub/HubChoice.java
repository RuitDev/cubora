package com.mcserver.discordbot.game.hub;

import java.util.ArrayList;
import java.util.List;

/** Where the choices stand in the 54-slot menu of a mode with several worlds: inside a frame, evenly spaced. Pure. */
final class HubChoice {

    static final int MOST = 28;
    private static final int[][] FEW = {{}, {4}, {2, 6}, {2, 4, 6}, {1, 3, 5, 7}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};

    private HubChoice() { }

    /** The slot of each of {@code n} choices, at most {@link #MOST}. */
    static List<Integer> slots(int n) {
        int count = Math.max(0, Math.min(MOST, n));
        int rows = (count + 6) / 7;
        int first = rows <= 2 ? 2 : 1;
        List<Integer> out = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            int here = count / rows + (row < count % rows ? 1 : 0);
            for (int col : FEW[here]) out.add((first + row) * 9 + col);
        }
        return out;
    }

    static boolean frame(int slot) {
        return slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8;
    }
}
