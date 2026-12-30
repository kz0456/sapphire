package dev.customcolors.cit;

import java.awt.image.BufferedImage;
import java.io.IOException;
import net.minecraft.client.resources.data.AnimationMetadataSection;

/**
 * A custom item picture in the 1.8.9 atlas.
 */
public final class CitSprite extends PackSprite {
    public CitSprite(String name) {
        super(name);
    }

    @Override
    public void loadSprite(BufferedImage[] images, AnimationMetadataSection animation) throws IOException {
        images[0] = CitPicture.fit(images[0], animation != null);
        super.loadSprite(images, animation);
        loaded = true;
    }
}
