package dev.customcolors.cit;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * A sprite only used by custom items.
 *
 * <p>Its animation only runs while an item with it is drawn, as packs can have hundreds.
 */
abstract class PackSprite extends TextureAtlasSprite {
    private static final int RUNS_ON_TICKS = 40;

    /**
     * Whether the picture could be read. The game uses its missing texture otherwise.
     */
    boolean loaded;
    private int drawnAt = -RUNS_ON_TICKS;

    PackSprite(String name) {
        super(name);
    }

    static void drawn(PackSprite[] sprites) {
        for (PackSprite sprite : sprites) {
            sprite.drawnAt = Cit.ticks;
        }
    }

    @Override
    public void updateAnimation() {
        if (Cit.ticks - drawnAt < RUNS_ON_TICKS) {
            super.updateAnimation();
        }
    }
}
