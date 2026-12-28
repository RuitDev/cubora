package com.mcserver.discordbot.linking;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Draws the front of a player's head for a profile picture: the face, and the second skin layer (hair, hat, glasses) a
 * little larger in front of it, as in the game. It fits into the circle Discord cuts out of a picture.
 */
final class HeadPicture {

    static final int SIZE = 512;
    /** Pixels for one pixel of the skin: the face, and the layer in front of it. */
    private static final int FACE = 38;
    private static final int LAYER = 43;

    private HeadPicture() { }

    /** @param skin a whole skin, 64 pixels wide or a multiple of it. @throws IOException when it is none */
    static byte[] png(BufferedImage skin) throws IOException {
        int unit = skin.getWidth() / 64;
        if (unit < 1 || skin.getWidth() % 64 != 0 || skin.getHeight() != skin.getWidth() && skin.getHeight() * 2 != skin.getWidth()) {
            throw new IOException("not a skin: " + skin.getWidth() + "x" + skin.getHeight());
        }
        BufferedImage face = skin.getSubimage(8 * unit, 8 * unit, 8 * unit, 8 * unit);
        BufferedImage layer = skin.getSubimage(40 * unit, 8 * unit, 8 * unit, 8 * unit);
        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(background(face));
        g.fillRect(0, 0, SIZE, SIZE);
        draw(g, face, 8 * FACE, 0, null);
        if (!solid(layer)) {
            draw(g, layer, 8 * LAYER, 7, new Color(0, 0, 0, 70));
            draw(g, layer, 8 * LAYER, 0, null);
        }
        g.dispose();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(out, "png", bytes);
        return bytes.toByteArray();
    }

    /** Draws a square part of the skin in the middle, moved down a bit; in one colour when {@code shadow} is given. */
    private static void draw(Graphics2D g, BufferedImage part, int size, int down, Color shadow) {
        int n = part.getWidth();
        int start = (SIZE - size) / 2;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                Color color = new Color(part.getRGB(x, y), true);
                if (color.getAlpha() == 0) continue;
                g.setColor(shadow != null ? shadow : color);
                int left = start + x * size / n;
                int top = start + y * size / n;
                g.fillRect(left, top + down, start + (x + 1) * size / n - left, start + (y + 1) * size / n - top);
            }
        }
    }

    /** Old skins without a second layer have one plain opaque colour there, which the game does not show either. */
    private static boolean solid(BufferedImage layer) {
        int first = layer.getRGB(0, 0);
        if (first >>> 24 != 255) return false;
        for (int y = 0; y < layer.getHeight(); y++) for (int x = 0; x < layer.getWidth(); x++) if (layer.getRGB(x, y) != first) return false;
        return true;
    }

    /** A calm, dark shade of the player's own colours. */
    private static Color background(BufferedImage face) {
        long r = 0;
        long g = 0;
        long b = 0;
        int n = face.getWidth() * face.getHeight();
        for (int y = 0; y < face.getHeight(); y++) {
            for (int x = 0; x < face.getWidth(); x++) {
                Color c = new Color(face.getRGB(x, y));
                r += c.getRed();
                g += c.getGreen();
                b += c.getBlue();
            }
        }
        float[] hsb = Color.RGBtoHSB((int) (r / n), (int) (g / n), (int) (b / n), null);
        return Color.getHSBColor((hsb[0] + 0.5f) % 1f, Math.min(0.45f, hsb[1] + 0.1f), 0.34f);
    }
}
