package dev.envoy.module.coloredfire;

import dev.sapphire.replay.ReplayState;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

import dev.envoy.Envoy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.util.ResourceLocation;

/**
 * A gray copy of the two fire textures for Colored Fire.
 *
 * <p>Fire has almost no blue, so multiplying the orange texture by blue would be nearly black. Multiplying a gray one
 * gives the color itself. Layer 0 is the left half and layer 1 the right one, with the frames below each other. It is
 * created from the selected packs on first use and after every resource reload.
 */
public final class FlameTexture {
    private static final ResourceLocation[] LAYERS = {
        new ResourceLocation("textures/blocks/fire_layer_0.png"),
        new ResourceLocation("textures/blocks/fire_layer_1.png")
    };
    private static final int MAX_HEIGHT = 8192;
    private static final long TICK_NANOS = 50000000L;

    /**
     * Gives the ID a texture object.
     *
     * <p>The renderer on 1.8.9 only gives storage to these, and draws others white.
     */
    private static final class Grey extends AbstractTexture {
        @Override public void loadTexture(IResourceManager manager) { }
    }

    private static Grey texture;
    private static int[] frameCounts = {1, 1};
    private static int rows = 1;
    private static volatile boolean stale = true;
    private static boolean listening;

    private FlameTexture() { }

    /**
     * Bind the gray fire.
     *
     * @return False if it could not be created, in which case the caller draws the normal fire.
     */
    public static boolean bind() {
        if (stale) rebuild();
        if (texture == null) return false;
        GlStateManager.bindTexture(texture.getGlTextureId());
        return true;
    }

    public static float minU(int layer) { return layer == 0 ? 0.0F : 0.5F; }
    public static float maxU(int layer) { return layer == 0 ? 0.5F : 1.0F; }

    /**
     * Returns the top of the current animation frame of a layer.
     *
     * <p>It advances by one frame per game tick like the default fire.
     */
    public static float frameTop(int layer) {
        long tick = ReplayState.nanos() / TICK_NANOS;
        return (int) (tick % frameCounts[layer]) / (float) rows;
    }

    public static float frameHeight() { return 1.0F / rows; }

    private static void rebuild() {
        stale = false;
        listen();
        if (texture != null) {
            texture.deleteGlTexture();
            texture = null;
        }
        try {
            IResourceManager manager = Minecraft.getMinecraft().getResourceManager();
            BufferedImage[] sources = new BufferedImage[LAYERS.length];
            for (int i = 0; i < LAYERS.length; i++) sources[i] = read(manager, LAYERS[i]);
            int size = sources[0].getWidth();
            int[] counts = new int[LAYERS.length];
            int frames = 1;
            for (int i = 0; i < LAYERS.length; i++) {
                counts[i] = Math.max(1, sources[i].getHeight() / sources[i].getWidth());
                frames = Math.max(frames, counts[i]);
            }
            frames = Math.min(frames, Math.max(1, MAX_HEIGHT / size));
            BufferedImage grey = new BufferedImage(size * LAYERS.length, size * frames, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < LAYERS.length; i++) {
                counts[i] = Math.min(counts[i], frames);
                FlamePixels.greyInto(sources[i], counts[i], size, grey, i * size);
            }
            Grey made = new Grey();
            TextureUtil.uploadTextureImageAllocate(made.getGlTextureId(), grey, false, false);
            texture = made;
            frameCounts = counts;
            rows = frames;
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[ColoredFire] grey fire texture unavailable, tinting the normal fire: {}", failure.toString());
        }
    }

    private static BufferedImage read(IResourceManager manager, ResourceLocation location) throws IOException {
        InputStream stream = manager.getResource(location).getInputStream();
        try {
            BufferedImage image = ImageIO.read(stream);
            if (image == null || image.getWidth() <= 0) throw new IOException("unreadable " + location);
            return image;
        } finally {
            stream.close();
        }
    }

    private static void listen() {
        if (listening) return;
        IResourceManager manager = Minecraft.getMinecraft().getResourceManager();
        if (!(manager instanceof IReloadableResourceManager)) return;
        listening = true;
        ((IReloadableResourceManager) manager).registerReloadListener(new IResourceManagerReloadListener() {
            @Override public void onResourceManagerReload(IResourceManager reloaded) { stale = true; }
        });
    }
}
