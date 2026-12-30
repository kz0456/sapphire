package dev.hcfopt;

import net.minecraft.util.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * The locations of armor textures by material, layer and overlay.
 *
 * <p>The game would otherwise format the path for every piece of armor on every entity in every frame. Each entry is what
 * the game itself returned for that key the first time.
 */
public final class ArmorTextures {
    /**
     * Indexed by (layer - 1) * 2 + (overlay ? 1 : 0).
     *
     * <p>Only the overlays the game uses are kept, which are none and "overlay".
     */
    @SuppressWarnings("unchecked")
    private static final Map<String, ResourceLocation>[] BY_NAME = new Map[] { new HashMap<String, ResourceLocation>(),
            new HashMap<String, ResourceLocation>(), new HashMap<String, ResourceLocation>(), new HashMap<String, ResourceLocation>() };

    private ArmorTextures() { }

    /**
     * Returns the cached location, or null if the game has to find it.
     */
    public static ResourceLocation get(String name, int layer, String overlay) {
        Map<String, ResourceLocation> map = map(layer, overlay);
        return map == null || name == null ? null : map.get(name);
    }

    public static void put(String name, int layer, String overlay, ResourceLocation location) {
        Map<String, ResourceLocation> map = map(layer, overlay);
        if (map != null && name != null && location != null) map.put(name, location);
    }

    private static Map<String, ResourceLocation> map(int layer, String overlay) {
        if (layer != 1 && layer != 2) return null;
        if (overlay == null) return BY_NAME[(layer - 1) * 2];
        return "overlay".equals(overlay) ? BY_NAME[(layer - 1) * 2 + 1] : null;
    }
}
