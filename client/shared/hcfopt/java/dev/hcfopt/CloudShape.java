package dev.hcfopt;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.util.ResourceLocation;

/**
 * Knows which cells of the cloud texture have a cloud, as a 256 by 256 grid.
 *
 * <p>The game's fancy clouds draw every tile with all of its side strips, and drop the transparent pixels one by one. With
 * the grid, the mesh only has the faces that can be seen. It is read again when the resource packs change. The game's
 * own mesh is used if the size of the texture is not a multiple of 256.
 */
public final class CloudShape {
    /**
     * Whether the grid is used.
     *
     * <p>{@code -Dsapphire.cloudshape=false} uses the game's mesh, which is still cached.
     */
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("sapphire.cloudshape"));

    public static final int SIZE = 256;

    /**
     * The lowest visible alpha.
     *
     * <p>Clouds are drawn at 0.8 alpha and the alpha test drops 0.1 and below, so a pixel needs more than 0.125. The empty
     * pixels in the game's own clouds.png have an alpha of 1 instead of 0.
     */
    private static final int VISIBLE_ALPHA = 32;
    private static final ResourceLocation CLOUDS = new ResourceLocation("textures/environment/clouds.png");

    private static boolean[] grid;
    private static boolean loaded;
    private static boolean listening;
    private static int generation;

    private CloudShape() { }

    /**
     * Returns a number that changes whenever the grid may have changed, so that a mesh built from an old one is
     * rebuilt.
     */
    public static int generation() {
        return generation;
    }

    /**
     * Returns the grid with the index x + z * 256, or null if the game's mesh has to be used.
     */
    public static boolean[] grid() {
        if (!enabled) return null;
        if (!loaded) load();
        return grid;
    }

    private static void load() {
        loaded = true;
        grid = null;
        Minecraft mc = Minecraft.getMinecraft();
        IResourceManager manager = mc.getResourceManager();
        if (!listening && manager instanceof IReloadableResourceManager) {
            listening = true;
            ((IReloadableResourceManager) manager).registerReloadListener(new IResourceManagerReloadListener() {
                @Override
                public void onResourceManagerReload(IResourceManager ignored) {
                    loaded = false;
                    grid = null;
                    generation++;
                }
            });
            loaded = true;
        }
        try {
            BufferedImage image;
            try (InputStream in = manager.getResource(CLOUDS).getInputStream()) {
                image = ImageIO.read(in);
            }
            if (image == null) return;
            int width = image.getWidth();
            int height = image.getHeight();
            if (width < SIZE || height < SIZE || width % SIZE != 0 || height % SIZE != 0) return;
            int sx = width / SIZE;
            int sz = height / SIZE;
            int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
            boolean[] cells = new boolean[SIZE * SIZE];
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    boolean any = false;
                    for (int dz = 0; dz < sz && !any; dz++) {
                        int row = (z * sz + dz) * width + x * sx;
                        for (int dx = 0; dx < sx; dx++) {
                            if ((argb[row + dx] >>> 24) >= VISIBLE_ALPHA) {
                                any = true;
                                break;
                            }
                        }
                    }
                    cells[x + z * SIZE] = any;
                }
            }
            grid = cells;
        } catch (Throwable t) {
            grid = null;
            HcfOptMod.problemOnce("cloud-shape", t);
        } finally {
            generation++;
        }
    }
}
