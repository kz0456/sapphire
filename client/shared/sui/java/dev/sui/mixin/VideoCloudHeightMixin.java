package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.world.WorldProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the Cloud height setting. The height in vanilla is 128.
 */
@Mixin(WorldProvider.class)
public abstract class VideoCloudHeightMixin {
  @Inject(method = "getCloudHeight", at = @At("RETURN"), cancellable = true, require = 0)
  private void sui$cloudHeight(CallbackInfoReturnable<Float> result) {
    if (GlobalOptions.cloudHeight != 128) result.setReturnValue((float) GlobalOptions.cloudHeight);
  }
}
