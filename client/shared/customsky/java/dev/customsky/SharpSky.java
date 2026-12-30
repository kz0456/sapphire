package dev.customsky;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.TextureMetadataSection;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;

/**
 * Creates sharpened copies of the pack's sky pictures for the Sky sharpness slider.
 *
 * <p>This runs on a worker thread, and the sky keeps its last picture until the new one is ready. Drawing costs the same
 * as with the plain sky.
 */
final class SharpSky extends AbstractTexture {
    /**
     * How much of the detail is added at 100%.
     */
    private static final float MAX_GAIN = 2.0F;
    private static final Map<ResourceLocation, SharpSky> COPIES = new HashMap<>();
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Sapphire sky pictures");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private boolean uploaded;
    private int asked;
    private volatile boolean busy;

    /**
     * Set by the worker before it clears {@link #busy}.
     */
    private BufferedImage ready;
    private boolean blur, clamp;

    private SharpSky() {
    }

    /**
     * Does nothing, as the picture comes from {@link #upload}.
     */
    @Override
    public void loadTexture(IResourceManager manager) {
    }

    /**
     * Returns the texture to draw instead of a sky picture, or -1 for the pack's own.
     *
     * <p>A new copy is requested when the slider moved.
     */
    static int texture(ResourceLocation location) {
        int strength = Math.min(100, Integer.getInteger("sapphire.skySharpness", 0));
        if (strength <= 0) {
            clear();
            return -1;
        }
        SharpSky copy = COPIES.get(location);
        if (copy == null) COPIES.put(location, copy = new SharpSky());
        if (!copy.busy) {
            copy.upload();
            if (copy.asked != strength) copy.make(location, strength);
        }
        return copy.uploaded ? copy.getGlTextureId() : -1;
    }

    /**
     * Forget every copy.
     *
     * <p>One that is still being created is dropped when it is done.
     */
    static void clear() {
        if (COPIES.isEmpty()) return;
        for (SharpSky copy : COPIES.values()) copy.deleteGlTexture();
        COPIES.clear();
    }

    private void upload() {
        BufferedImage image = ready;
        if (image == null) return;
        ready = null;
        // the renderer on 1.8.9 only gives storage to IDs that belong to a texture object
        TextureUtil.uploadTextureImageAllocate(getGlTextureId(), image, blur, clamp);
        uploaded = true;
    }

    private void make(ResourceLocation location, int strength) {
        asked = strength;
        busy = true;
        IResourceManager manager = Minecraft.getMinecraft().getResourceManager();
        WORKER.execute(() -> {
            try {
                read(manager.getResource(location), strength / 100.0F * MAX_GAIN);
            } catch (Throwable e) {
                LogManager.getLogger("CustomSky").warn("Could not sharpen {}: {}", location, e.toString());
            } finally {
                busy = false;
            }
        });
    }

    private void read(IResource resource, float gain) throws IOException {
        BufferedImage image;
        try (InputStream in = resource.getInputStream()) {
            image = ImageIO.read(in);
        }
        if (image == null) throw new IOException("unreadable picture");
        if (resource.hasMetadata()) {
            TextureMetadataSection section = (TextureMetadataSection) resource.getMetadata("texture");
            if (section != null) {
                blur = section.getTextureBlur();
                clamp = section.getTextureClamp();
            }
        }
        int width = image.getWidth(), height = image.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        sharpen(image.getRGB(0, 0, width, height, null, 0, width), ((DataBufferInt) out.getRaster().getDataBuffer()).getData(),
                width, height, gain);
        ready = out;
    }

    /**
     * Add the difference of each pixel from its blurred surroundings.
     *
     * <p>The six faces of the 3x2 grid are handled separately. A neighbor in the grid is not one in the sky, and mixing
     * them would draw lines along the edges of the cube.
     */
    static void sharpen(int[] from, int[] to, int width, int height, float gain) {
        for (int y = 0; y < height; y++) {
            int row = y * 2 / height;
            int up = Math.max(y - 1, (row * height + 1) / 2) * width;
            int down = Math.min(y + 1, ((row + 1) * height + 1) / 2 - 1) * width;
            int here = y * width;
            for (int column = 0; column < 3; column++) {
                int first = (column * width + 2) / 3, last = ((column + 1) * width + 2) / 3 - 1;
                for (int x = first; x <= last; x++) {
                    int pixel = from[here + x];
                    if (pixel >>> 24 == 0) {
                        to[here + x] = pixel;
                        continue;
                    }
                    int left = Math.max(x - 1, first), right = Math.min(x + 1, last);
                    int a = seen(from[up + left], pixel), b = seen(from[up + x], pixel), c = seen(from[up + right], pixel);
                    int d = seen(from[here + left], pixel), e = seen(from[here + right], pixel);
                    int f = seen(from[down + left], pixel), g = seen(from[down + x], pixel), h = seen(from[down + right], pixel);
                    int result = pixel & 0xFF000000;
                    for (int shift = 0; shift <= 16; shift += 8) {
                        int value = pixel >> shift & 255;
                        int around = (a >> shift & 255) + (c >> shift & 255) + (f >> shift & 255) + (h >> shift & 255)
                                + 2 * ((b >> shift & 255) + (d >> shift & 255) + (e >> shift & 255) + (g >> shift & 255)) + 4 * value;
                        int sharp = Math.round(value + (value - around / 16.0F) * gain);
                        result |= Math.max(0, Math.min(255, sharp)) << shift;
                    }
                    to[here + x] = result;
                }
            }
        }
    }

    /**
     * Returns a neighbor, or the pixel itself if the neighbor is transparent and has no color of its own.
     */
    private static int seen(int neighbour, int pixel) {
        return neighbour >>> 24 == 0 ? pixel : neighbour;
    }
}
