package dev.customsky;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CustomSky implements IResourceManagerReloadListener {
    private static final Logger LOG = LogManager.getLogger("CustomSky");
    private static final String[] ROOTS = {"mcpatcher", "optifine"};
    private static final int[] WORLDS = {0, 1};

    /**
     * The number of missing indices after which the list of layers of a world has ended.
     */
    private static final int MAX_GAP = 8;
    private static final Map<Integer, List<SkyLayer>> LAYERS = new HashMap<>();
    private static final Map<Integer, ResourceLocation> SUNS = new HashMap<>();
    private static final Map<Integer, ResourceLocation> MOONS = new HashMap<>();

    /**
     * Every sky picture used since the game started, including those of packs that are no longer selected.
     */
    private static final Set<ResourceLocation> USED = new HashSet<>();

    private CustomSky() {
    }

    public static void register() {
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager()).registerReloadListener(new CustomSky());
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        LAYERS.clear();
        SharpSky.clear();
        SUNS.clear();
        MOONS.clear();
        if ("false".equals(System.getProperty("sapphire.customSky"))) return;
        for (int world : WORLDS) {
            for (String root : ROOTS) {
                celestial(manager, SUNS, root, world, "sun.png");
                celestial(manager, MOONS, root, world, "moon_phases.png");
                List<SkyLayer> layers = load(manager, root, world);
                if (!layers.isEmpty()) {
                    LAYERS.put(world, layers);
                    for (SkyLayer layer : layers) USED.add(layer.texture);
                    LOG.info("Loaded {} sky layers for world {} from {}", layers.size(), world, root);
                    break;
                }
            }
        }
    }

    private static void celestial(IResourceManager manager, Map<Integer, ResourceLocation> into, String root, int world, String file) {
        if (into.containsKey(world)) return;
        ResourceLocation location = new ResourceLocation("minecraft", root + "/sky/world" + world + "/" + file);
        try {
            manager.getResource(location).getInputStream().close();
            into.put(world, location);
            USED.add(location);
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /**
     * Whether this is a picture of a pack's sky, which has to be loaded again from the packs that are now selected.
     */
    public static boolean ownsTexture(ResourceLocation location) {
        if (USED.contains(location)) return true;
        if (!"minecraft".equals(location.getResourceDomain())) return false;
        String path = location.getResourcePath();
        for (String root : ROOTS) if (path.startsWith(root + "/sky/")) return true;
        return false;
    }

    /**
     * Returns the texture for the sun or moon.
     *
     * <p>This is the pack's if it has one and the world has custom sky layers.
     */
    public static ResourceLocation celestial(ResourceLocation original, boolean sun) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world == null || !active()) return original;
        ResourceLocation replacement = (sun ? SUNS : MOONS).get(world.provider.getDimensionId());
        return replacement != null ? replacement : original;
    }

    private static List<SkyLayer> load(IResourceManager manager, String root, int world) {
        List<SkyLayer> layers = new ArrayList<>();
        String directory = root + "/sky/world" + world + "/";
        int misses = 0;
        for (int index = 0; misses < MAX_GAP; index++) {
            String path = directory + "sky" + index + ".properties";
            Properties properties = new Properties();
            try (InputStream in = manager.getResource(new ResourceLocation("minecraft", path)).getInputStream()) {
                properties.load(in);
            } catch (IOException e) {
                if (index > 0) misses++;
                continue;
            } catch (RuntimeException e) {
                LOG.warn("Could not read {}: {}", path, e.toString());
                continue;
            }
            misses = 0;
            SkyLayer layer = SkyLayer.parse(properties, path, directory + "sky" + index + ".png");
            if (layer == null) {
                LOG.warn("Skipping invalid sky layer {}", path);
                continue;
            }
            try {
                manager.getResource(layer.texture).getInputStream().close();
                layers.add(layer);
            } catch (IOException e) {
                LOG.warn("Skipping sky layer {}: no texture {}", path, layer.texture);
            }
        }
        return layers;
    }

    private static List<SkyLayer> current() {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        if (world == null || LAYERS.isEmpty()) return Collections.emptyList();
        List<SkyLayer> layers = LAYERS.get(world.provider.getDimensionId());
        return layers == null ? Collections.<SkyLayer>emptyList() : layers;
    }

    public static boolean active() {
        return !current().isEmpty();
    }

    /**
     * Draw the layers of the current world.
     *
     * <p>This leaves blending on and the color white. The caller restores its blend function.
     */
    public static void render(float partialTicks) {
        List<SkyLayer> layers = current();
        if (layers.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        WorldClient world = mc.theWorld;
        double worldTime = world.getWorldTime() + partialTicks;
        float rain = world.getRainStrength(partialTicks);
        float angle = world.getCelestialAngle(partialTicks) * 360.0F;
        GlStateManager.disableCull();
        for (SkyLayer layer : layers) {
            // request this before the layer is visible, so that its sharpened copy is ready when it fades in
            int sharp = SharpSky.texture(layer.texture);
            float brightness = layer.brightness(worldTime, rain);
            if (brightness < 1.0E-4F) continue;
            if (sharp >= 0) GlStateManager.bindTexture(sharp);
            else mc.getTextureManager().bindTexture(layer.texture);
            float[][] parts = layer.faces.parts(layer.texture, layer.blend);
            layer.blend.apply(brightness);
            GlStateManager.pushMatrix();
            GlStateManager.rotate(-90.0F, 0.0F, 1.0F, 0.0F);
            if (layer.rotate) GlStateManager.rotate(angle * layer.speed, layer.axisX, layer.axisY, layer.axisZ);
            GlStateManager.rotate(90.0F, 0.0F, 1.0F, 0.0F);
            drawCube(parts);
            GlStateManager.popMatrix();
        }
        GlStateManager.enableBlend();
        GlStateManager.enableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * Half the size packs are made for.
     *
     * <p>The corners are then 87 blocks away instead of 173, which is within the 128 blocks the game draws the sky up to
     * at render distance 4. They would be cut off otherwise. The sky is drawn without fog or depth, so this does not
     * change its look.
     */
    private static final double SCALE = 0.5;

    /**
     * Draw all six faces from a grid of 3x2, which has bottom, top and south in the top row and west, north and east in
     * the bottom row.
     *
     * <p>The game's own lower sky is turned off while a custom sky is on.
     */
    private static void drawCube(float[][] parts) {
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer buffer = tessellator.getWorldRenderer();
        buffer.begin(7, DefaultVertexFormats.POSITION_TEX);
        face(buffer, parts, -100, -100, -100, -100, -100, 100, 100, -100, 100, 100, -100, -100, 0, 0);
        face(buffer, parts, -100, 100, -100, -100, -100, -100, 100, -100, -100, 100, 100, -100, 1, 1);
        face(buffer, parts, 100, 100, 100, 100, -100, 100, -100, -100, 100, -100, 100, 100, 2, 0);
        face(buffer, parts, -100, 100, 100, -100, 100, -100, 100, 100, -100, 100, 100, 100, 1, 0);
        face(buffer, parts, 100, 100, -100, 100, -100, -100, 100, -100, 100, 100, 100, 100, 2, 1);
        face(buffer, parts, -100, 100, 100, -100, -100, 100, -100, -100, -100, -100, 100, -100, 0, 1);
        tessellator.draw();
    }

    /**
     * Draw a face.
     *
     * <p>The corners a, b, c and d are the top left, bottom left, bottom right and top right of the picture.
     */
    private static void face(WorldRenderer b, float[][] parts, double ax, double ay, double az, double bx, double by, double bz, double cx,
                             double cy, double cz, double dx, double dy, double dz, int column, int row) {
        float[] part = parts[row * 3 + column];
        if (part == null) return;
        for (int corner = 0; corner < 4; corner++) {
            double right = part[corner < 2 ? 0 : 2], down = part[corner == 0 || corner == 3 ? 1 : 3];
            double x = ax + (dx - ax) * right + (bx - ax) * down;
            double y = ay + (dy - ay) * right + (by - ay) * down;
            double z = az + (dz - az) * right + (bz - az) * down;
            b.pos(x * SCALE, y * SCALE, z * SCALE).tex((column + right) / 3.0, (row + down) * 0.5).endVertex();
        }
    }
}
