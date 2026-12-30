package dev.customsky;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/**
 * Knows which part of each cube face of a layer has something on it.
 *
 * <p>Packs can have up to thirty layers, most of which only have a sun or a few stars on one face. An empty face would
 * cost the graphics card as much as a full one.
 */
final class SkyFaces {
    /**
     * The left, top, right and bottom of the used part of each face, row by row in the picture. Null if a face is
     * empty.
     */
    static final float[][] WHOLE = {{0, 0, 1, 1}, {0, 0, 1, 1}, {0, 0, 1, 1}, {0, 0, 1, 1}, {0, 0, 1, 1}, {0, 0, 1, 1}};

    private volatile float[][] parts = WHOLE;
    private boolean asked;

    /**
     * Returns the parts to draw.
     *
     * <p>This is everything until the worker thread has checked the picture.
     */
    float[][] parts(ResourceLocation picture, BlendMode blend) {
        if (!asked) {
            asked = true;
            if (leavesAlone(blend, 0)) look(picture, blend);
        }
        return parts;
    }

    private void look(ResourceLocation picture, BlendMode blend) {
        IResourceManager manager = Minecraft.getMinecraft().getResourceManager();
        SharpSky.WORKER.execute(() -> {
            try (InputStream in = manager.getResource(picture).getInputStream()) {
                BufferedImage image = ImageIO.read(in);
                if (image == null) throw new IOException("unreadable picture");
                parts = find(image, blend);
            } catch (Throwable e) {
                LogManager.getLogger("CustomSky").warn("Could not look through {}: {}", picture, e.toString());
            }
        });
    }

    static float[][] find(BufferedImage image, BlendMode blend) {
        int width = image.getWidth(), height = image.getHeight();
        int[][] found = new int[6][];
        int[] line = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, line, 0, width);
            for (int x = 0; x < width; x++) {
                if (leavesAlone(blend, line[x])) continue;
                // a smoothed picture spreads each pixel over its neighbors, including those of the next face
                for (int row = Math.max(0, y - 1) * 2 / height; row <= Math.min(1, (y + 2) * 2 / height); row++) {
                    for (int column = Math.max(0, x - 1) * 3 / width; column <= Math.min(2, (x + 2) * 3 / width); column++) {
                        int[] box = found[row * 3 + column];
                        if (box == null) box = found[row * 3 + column] = new int[] {x, y, x, y};
                        box[0] = Math.min(box[0], x);
                        box[1] = Math.min(box[1], y);
                        box[2] = Math.max(box[2], x);
                        box[3] = Math.max(box[3], y);
                    }
                }
            }
        }
        float[][] parts = new float[6][];
        for (int face = 0; face < 6; face++) {
            int[] box = found[face];
            if (box == null) continue;
            float left = part((box[0] - 1) * 3.0F / width - face % 3), right = part((box[2] + 2) * 3.0F / width - face % 3);
            float top = part((box[1] - 1) * 2.0F / height - face / 3), bottom = part((box[3] + 2) * 2.0F / height - face / 3);
            // a large part is drawn as the whole face, so its pixels land in exactly the same place
            parts[face] = (right - left) * (bottom - top) > 0.75F ? WHOLE[face] : new float[] {left, top, right, bottom};
        }
        return parts;
    }

    private static float part(float value) {
        return Math.max(0, Math.min(1, value));
    }

    /**
     * Whether drawing this pixel changes nothing behind it.
     */
    private static boolean leavesAlone(BlendMode blend, int pixel) {
        switch (blend) {
            case ADD: return pixel >>> 24 == 0 || (pixel & 0xFFFFFF) == 0;
            case ALPHA: return pixel >>> 24 == 0;
            case SCREEN: case DODGE: case BURN: return (pixel & 0xFFFFFF) == 0;
            default: return false;
        }
    }
}
