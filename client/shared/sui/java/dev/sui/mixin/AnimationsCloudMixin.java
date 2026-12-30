package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderGlobal.class)
public abstract class AnimationsCloudMixin {
  /**
   * Stops the cloud tick counter, which freezes the clouds without hiding them or the sky.
   */
  @Inject(method = "updateClouds", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$freezeClouds(CallbackInfo ci) {
    if (!GlobalOptions.animationEnabled("sky_clouds")) ci.cancel();
  }
}
