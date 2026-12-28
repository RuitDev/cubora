package com.mcserver.discordbot.game.twist;

/**
 * At every sound nobody has recorded yet the game stops, and a player who is drawn makes it. All of that is done by the
 * module {@code sounds}, which asks {@link TwistsModule#playing} where this runs.
 */
final class SoundsTwist extends Twist {

    static final String ID = "be-the-sounds";
    static final Info INFO = Info.of(ID, "Be the sounds", "At every new sound the game stops, and one of you has to make it.", "JUKEBOX", SoundsTwist::new)
            .how("Play as usual. When a new sound comes up, the game stops and one of you is drawn.",
                    "Whoever is drawn records the sound, and from then on the game sounds like that.");
}
