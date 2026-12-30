package dev.replay.mixin.host;

import java.awt.image.BufferedImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Gives access to a resource pack entry.
 *
 * <p>The target is given by name, as the class is called differently in the sources of the two versions.
 */
@Mixin(targets = "net.minecraft.client.resources.ResourcePackRepository$Entry")
public interface PackEntryAccessor {
  /**
   * Returns the picture of the pack, or the game's own if it has none.
   */
  @Accessor("texturePackIcon")
  BufferedImage host$icon();
}
