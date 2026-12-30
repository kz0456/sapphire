package dev.customcolors.cit;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Prepares a picture of a pack for the texture atlas, which needs square frames and drops its mipmaps for tiny ones.
 */
public final class CitPicture {
    private static final int SMALLEST = 16;

    private CitPicture() {
    }

    public static BufferedImage fit(BufferedImage image, boolean animated) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (animated && height >= width) {
            int frames = height / width;
            int side = side(width);
            return side == width && height == width * frames ? image : draw(image, side, side * frames, side, side * height / width);
        }
        int longest = Math.max(width, height);
        int side = side(longest);
        return side == width && side == height ? image : draw(image, side, side, side * width / longest, side * height / longest);
    }

    /**
     * Returns the size itself if every mipmap level can halve it, or the next power of two.
     */
    private static int side(int size) {
        if (Integer.lowestOneBit(size) >= SMALLEST) {
            return size;
        }
        int side = SMALLEST;
        while (side < size) {
            side <<= 1;
        }
        return side;
    }

    private static BufferedImage draw(BufferedImage image, int width, int height, int drawnWidth, int drawnHeight) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(image, 0, 0, Math.max(1, drawnWidth), Math.max(1, drawnHeight), null);
        g.dispose();
        return out;
    }
}
