package com.mcserver.discordbot.game.gui;

/** Where things go in a chest menu with a frame: centred rows inside a border of glass. Pure. */
public final class Layout {

    /** Entries one framed screen holds: four rows of seven. */
    public static final int PER_SCREEN = 28;

    private Layout() { }

    /** Rows of the chest, frame included, for this many entries. */
    public static int rows(int count) {
        int inner = (Math.min(PER_SCREEN, Math.max(1, count)) + 6) / 7;
        return inner + 2;
    }

    /**
     * The slot of each entry. Up to four in a row stand with a gap between them; every row is centred.
     */
    public static int[] slots(int count) {
        int n = Math.min(PER_SCREEN, Math.max(0, count));
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            int row = i / 7;
            int inRow = Math.min(7, n - row * 7);
            int at = i % 7;
            int column = inRow <= 4 ? 4 - (inRow - 1) + at * 2 : 1 + (7 - inRow) / 2 + at;
            // Six in a row leave the middle free, so that they stay even.
            if (inRow == 6) column = at < 3 ? 1 + at : 2 + at;
            out[i] = (row + 1) * 9 + column;
        }
        return out;
    }
}
