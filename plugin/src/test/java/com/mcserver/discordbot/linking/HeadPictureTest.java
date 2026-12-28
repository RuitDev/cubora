package com.mcserver.discordbot.linking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class HeadPictureTest {

    private static final int SKIN = 0xFFE0AC69;
    private static final int HAIR = 0xFF3B2412;
    private static final int MIDDLE = HeadPicture.SIZE / 2;

    /** A skin with this face, and a second layer that has only its top row and, if asked for, everything. */
    private static BufferedImage skin(int width, int height, boolean wholeLayer) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int unit = width / 64;
        for (int y = 8 * unit; y < 16 * unit; y++) {
            for (int x = 8 * unit; x < 16 * unit; x++) out.setRGB(x, y, SKIN);
            for (int x = 40 * unit; x < 48 * unit; x++) if (wholeLayer || y < 9 * unit) out.setRGB(x, y, HAIR);
        }
        return out;
    }

    private static BufferedImage drawn(BufferedImage skin) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(HeadPicture.png(skin)));
    }

    @Test
    void theSecondLayerStandsInFrontOfTheFaceAndIsLarger() throws IOException {
        for (int width : new int[] {64, 128}) {
            BufferedImage head = drawn(skin(width, width, false));
            assertEquals(HeadPicture.SIZE, head.getWidth());
            assertEquals(SKIN, head.getRGB(MIDDLE, MIDDLE));
            // Above and left of where the face itself begins.
            assertEquals(HAIR, head.getRGB(MIDDLE - 8 * 38 / 2 - 10, MIDDLE - 8 * 38 / 2 - 10));
        }
    }

    @Test
    void anOldSkinWithoutASecondLayerShowsItsFace() throws IOException {
        assertEquals(SKIN, drawn(skin(64, 32, true)).getRGB(MIDDLE, MIDDLE));
    }

    @Test
    void anotherPictureIsRefused() {
        assertThrows(IOException.class, () -> HeadPicture.png(new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB)));
    }
}
