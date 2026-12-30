package dev.customcolors.cit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ResourceLocation;

/**
 * What a loaded rule uses instead of the game's pictures.
 */
public final class CitLook {
    final CitRule rule;

    /**
     * The atlas name for everything that is not in {@link #sprites}, or null.
     */
    public String sprite;

    /**
     * The atlas names by the name of the picture they replace.
     */
    public final Map<String, String> sprites = new HashMap<String, String>();
    public CitModel model;
    public final Map<String, CitModel> models = new HashMap<String, CitModel>();

    /**
     * What this look made of each model or icon of the game, kept as long as the atlas exists.
     */
    public final Map<Object, Object> made = new IdentityHashMap<Object, Object>();
    private PackSprite[] drawn = {};
    ResourceLocation worn;
    final Map<String, ResourceLocation> wornBy = new HashMap<String, ResourceLocation>();
    private final Map<ResourceLocation, ResourceLocation> wornFor = new HashMap<ResourceLocation, ResourceLocation>();

    CitLook(CitRule rule) {
        this.rule = rule;
    }

    boolean isEmpty() {
        return sprite == null && sprites.isEmpty() && model == null && models.isEmpty() && worn == null && wornBy.isEmpty();
    }

    /**
     * Keep the animations of this look running.
     */
    void drawn() {
        PackSprite.drawn(drawn);
    }

    /**
     * Add a sprite this look draws.
     *
     * @return Whether its picture could be read.
     */
    boolean draws(TextureAtlasSprite sprite) {
        if (!(sprite instanceof PackSprite)) {
            return sprite != null;
        }
        List<PackSprite> all = new ArrayList<PackSprite>(Arrays.asList(drawn));
        all.add((PackSprite) sprite);
        drawn = all.toArray(new PackSprite[0]);
        return ((PackSprite) sprite).loaded;
    }

    /**
     * Returns the atlas name that replaces a picture of the game, or null to keep it.
     */
    public String spriteFor(String name) {
        String own = sprites.get(name);
        return own != null ? own : sprite;
    }

    public CitModel modelFor(String name) {
        CitModel own = models.get(name);
        return own != null ? own : model;
    }

    /**
     * Returns the worn texture that replaces {@code vanilla}, such as
     * {@code textures/models/armor/diamond_layer_1.png}.
     */
    ResourceLocation wornFor(ResourceLocation vanilla) {
        ResourceLocation known = wornFor.get(vanilla);
        if (known == null) {
            known = wornBy.get(CitPaths.name(vanilla.getResourcePath()));
            if (known == null) {
                known = worn != null ? worn : vanilla;
            }
            wornFor.put(vanilla, known);
        }
        return known;
    }
}
