package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.util.MouseFilter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Forgets the last mouse movement once the smooth camera ends, as 1.8.9 does.
 *
 * <p>The next zoom or Freelook would otherwise start by finishing it.
 */
// the first one applied runs last, and has to see whether another mixin forces the smooth camera on
@Mixin(value = EntityRenderer.class, priority = 900)
public abstract class SmoothCameraEntityRendererMixin {
  @Shadow private MouseFilter mouseFilterXAxis;
  @Shadow private MouseFilter mouseFilterYAxis;
  @Shadow private float smoothCamYaw;
  @Shadow private float smoothCamPitch;
  @Shadow private float smoothCamFilterX;
  @Shadow private float smoothCamFilterY;

  @ModifyExpressionValue(method = "updateRenderer",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;smoothCamera:Z"), require = 0)
  private boolean sui$forgetMovement(boolean smooth) {
    if (!smooth) {
      mouseFilterXAxis = new MouseFilter();
      mouseFilterYAxis = new MouseFilter();
      smoothCamYaw = smoothCamPitch = smoothCamFilterX = smoothCamFilterY = 0f;
    }
    return smooth;
  }
}
