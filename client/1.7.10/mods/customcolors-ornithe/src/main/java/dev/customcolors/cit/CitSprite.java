package dev.customcolors.cit;

import java.awt.image.BufferedImage;
import net.minecraft.client.resources.data.AnimationMetadataSection;

/**
 * The picture of a custom item in the item atlas of 1.7.10.
 */
public final class CitSprite extends PackSprite {
    public CitSprite(String name) {
        super(name);
    }

    @Override
    public void loadSprite(BufferedImage[] images, AnimationMetadataSection animation, boolean anisotropic) {
        images[0] = CitPicture.fit(images[0], animation != null);
        super.loadSprite(images, animation, anisotropic);
        loaded = true;
    }
}
