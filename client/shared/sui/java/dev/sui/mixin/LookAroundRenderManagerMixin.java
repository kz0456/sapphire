package dev.sui.mixin;

import dev.sui.feature.lookaround.LookAroundModule;
import net.minecraft.client.renderer.entity.RenderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns nametags and other flat parts of entities towards the camera of Freelook.
 *
 * <p>The front view stays turned around. The player holds the angles of the camera while they are cached.
 */
@Mixin(RenderManager.class)
public abstract class LookAroundRenderManagerMixin {
  @Inject(method = "cacheActiveRenderInfo", at = @At("HEAD"), require = 0)
  private void sui$lookAroundLend(CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.lendAngles();
  }

  @Inject(method = "cacheActiveRenderInfo", at = @At("RETURN"), require = 0)
  private void sui$lookAroundGiveBack(CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.returnAngles();
  }
}
