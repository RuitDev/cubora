package com.mcserver.discordbot.game.twist;

import java.util.List;

/**
 * One screen of {@code /challenge}: a title, some lines and buttons. Only what it says, not how it looks, so that
 * another way of drawing it (a dialog instead of a chest) can use the same. A click hands {@link Button#action} to
 * {@link TwistsModule#act}. Texts are in English; whoever draws them translates.
 */
public record ChallengeScreen(String title, List<String> text, List<Button> buttons) {

    public enum State {
        NORMAL,
        /** Ticked. */
        CHOSEN,
        /** Can't be done now; {@link Button#about} says why. */
        BLOCKED
    }

    /**
     * @param action  what a click does
     * @param icon    the name of an item that stands for it
     * @param control true for what runs the screen (start, stop, back), false for something to choose
     */
    public record Button(String action, String name, List<String> about, String icon, State state, boolean control) { }

    /** What is being looked at. {@code world} is null until one is picked. */
    public record View(String world, String page, int seekers) {

        public static final String CHOOSE = "choose";
        public static final String WHERE = "where";
        public static final String SHEEP = "sheep";

        View page(String next) {
            return new View(world, next, seekers);
        }
    }
}
