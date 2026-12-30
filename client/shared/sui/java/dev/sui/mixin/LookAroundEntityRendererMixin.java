package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.feature.lookaround.LookAroundModule;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Places the camera at the angles of Freelook, which are lent to the player during the setup.
 *
 * <p>The orbit distance can glide, and the mouse can be smoothed.
 */
@Mixin(EntityRenderer.class)
public abstract class LookAroundEntityRendererMixin {
  @Shadow private float thirdPersonDistance;
  @Shadow private float thirdPersonDistanceTemp;
  @Unique private float sui$ownDistance, sui$ownDistanceTemp;
  @Unique private boolean sui$distanceLent;

  @Inject(method = "orientCamera", at = @At("HEAD"), require = 0)
  private void sui$lookAroundLend(float partialTicks, CallbackInfo ci) {
    LookAroundModule look = LookAroundModule.instance();
    if (look == null) return;
    look.lendAngles();
    float scale = look.orbitScale();
    if (scale < 1f && !sui$distanceLent) {
      // the orbit distance is read several times, so scale the fields themselves for the duration of the method
      sui$distanceLent = true;
      sui$ownDistance = thirdPersonDistance;
      sui$ownDistanceTemp = thirdPersonDistanceTemp;
      thirdPersonDistance *= scale;
      thirdPersonDistanceTemp *= scale;
    }
  }

  @Inject(method = "orientCamera", at = @At("RETURN"), require = 0)
  private void sui$lookAroundGiveBack(float partialTicks, CallbackInfo ci) {
    if (sui$distanceLent) {
      sui$distanceLent = false;
      thirdPersonDistance = sui$ownDistance;
      thirdPersonDistanceTemp = sui$ownDistanceTemp;
    }
    LookAroundModule look = LookAroundModule.instance();
    if (look != null) look.returnAngles();
  }

  @ModifyExpressionValue(method = {"updateCameraAndRender", "updateRenderer"},
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;smoothCamera:Z"), require = 0)
  private boolean sui$lookAroundSmoothCamera(boolean vanilla) {
    if (vanilla) return true;
    LookAroundModule look = LookAroundModule.instance();
    return look != null && look.forcesSmoothCamera();
  }

  @ModifyArg(method = "updateRenderer",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/MouseFilter;smooth(FF)F"), index = 1, require = 0)
  private float sui$lookAroundSmoothing(float vanilla) {
    LookAroundModule look = LookAroundModule.instance();
    return look == null ? vanilla : look.smoothingStep(vanilla);
  }
}
