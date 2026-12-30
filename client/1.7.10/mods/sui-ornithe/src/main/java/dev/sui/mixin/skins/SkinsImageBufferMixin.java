package dev.sui.mixin.skins;

import dev.sui.Sui;
import dev.sui.skins.SkinImage;
import java.awt.image.BufferedImage;
import net.minecraft.client.renderer.ImageBufferDownload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps downloaded skins at 64x64.
 *
 * <p>The game crops them to 64x32, which removes the second layer and the separate left limbs. Old 64x32 skins are
 * widened, and vanilla's crop still runs if that fails.
 */
@Mixin(ImageBufferDownload.class)
public abstract class SkinsImageBufferMixin {
  @Inject(method = "parseUserSkin(Ljava/awt/image/BufferedImage;)Ljava/awt/image/BufferedImage;", at = @At("HEAD"),
      cancellable = true, require = 0)
  private void sui$keepFullSkin(BufferedImage image, CallbackInfoReturnable<BufferedImage> cir) {
    if (image == null) return;
    try {
      cir.setReturnValue(SkinImage.toModern(image));
    } catch (Throwable error) {
      Sui.reportOnce("64x64 skins", error);
    }
  }
}
