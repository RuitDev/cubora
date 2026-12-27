package com.mcserver.discordbot.game.hub;

/** Where the choices stand in the chest of game modes: lines of up to seven, each line centred. Pure. */
final class HubChoice {

    static final int PER_LINE = 7;
    static final int LINES = 4;
    private static final int[][] COLUMNS = {{}, {4}, {3, 5}, {2, 4, 6}, {1, 3, 5, 7}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};

    private HubChoice() { }

    /** Rows of the chest, the one with the buttons at the bottom included. */
    static int rows(int lines) {
        return lines <= 1 ? 4 : lines == 2 ? 5 : 6;
    }

    /** The row of the chest a line stands in. */
    static int row(int line, int lines) {
        return lines == 2 ? 1 + line * 2 : 1 + line;
    }

    static int[] columns(int choices) {
        return COLUMNS[Math.min(PER_LINE, choices)];
    }
}
