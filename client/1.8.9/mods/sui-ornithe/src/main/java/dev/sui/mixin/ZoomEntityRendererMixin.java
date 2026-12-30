package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.zoom.ZoomModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the zoom: divides the final FOV, slows the mouse, forces the cinematic camera, hides the HUD and calms the
 * bob.
 */
@Mixin(EntityRenderer.class)
public abstract class ZoomEntityRendererMixin {
  @Inject(method = "getFOVModifier", at = @At("RETURN"), cancellable = true, require = 0)
  private void sui$zoomFov(float partialTicks, boolean worldPass, CallbackInfoReturnable<Float> cir) {
    ZoomModule zoom = ZoomModule.instance();
    if (zoom == null) return;
    try {
      float fov = cir.getReturnValueF();
      float zoomed = zoom.zoomedFov(fov, partialTicks, worldPass);
      if (zoomed != fov) cir.setReturnValue(zoomed);
    } catch (Throwable error) {
      Sui.reportOnce("zoom fov", error);
    }
  }

  @ModifyExpressionValue(method = {"updateCameraAndRender", "updateRenderer"},
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;mouseSensitivity:F"), require = 0)
  private float sui$zoomSensitivity(float vanilla) {
    ZoomModule zoom = ZoomModule.instance();
    if (zoom == null) return vanilla;
    try {
      return zoom.sensitivity(vanilla);
    } catch (Throwable error) {
      Sui.reportOnce("zoom sensitivity", error);
      return vanilla;
    }
  }

  @ModifyExpressionValue(method = {"updateCameraAndRender", "updateRenderer"},
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;smoothCamera:Z"), require = 0)
  private boolean sui$zoomSmoothCamera(boolean vanilla) {
    if (vanilla) return true;
    ZoomModule zoom = ZoomModule.instance();
    return zoom != null && zoom.forcesSmoothCamera();
  }

  @ModifyArg(method = "updateRenderer",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/MouseFilter;smooth(FF)F"), index = 1, require = 0)
  private float sui$zoomSmoothing(float vanilla) {
    ZoomModule zoom = ZoomModule.instance();
    return zoom == null ? vanilla : zoom.smoothingStep(vanilla);
  }

  @ModifyExpressionValue(method = "updateCameraAndRender",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;hideGUI:Z"), require = 0)
  private boolean sui$zoomHideHud(boolean vanilla) {
    if (vanilla) return true;
    ZoomModule zoom = ZoomModule.instance();
    return zoom != null && zoom.hidesHud();
  }

  @WrapOperation(method = "setupCameraTransform",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;setupViewBobbing(F)V"), require = 0)
  private void sui$zoomWorldBob(EntityRenderer self, float partialTicks, Operation<Void> original) {
    sui$calmBob(false, self, partialTicks, original);
  }

  @WrapOperation(method = "renderHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;setupViewBobbing(F)V"), require = 0)
  private void sui$zoomHandBob(EntityRenderer self, float partialTicks, Operation<Void> original) {
    sui$calmBob(true, self, partialTicks, original);
  }

  /**
   * Scales the player's camera yaw by the zoom's bob factor for the length of the call.
   *
   * <p>setupViewBobbing reads the pair more than once and field targets only reach the first read, so the fields
   * themselves are scaled.
   */
  @Unique
  private static void sui$calmBob(boolean hand, EntityRenderer self, float partialTicks, Operation<Void> original) {
    ZoomModule zoom = ZoomModule.instance();
    if (zoom != null) zoom.bobStart(hand);
    EntityPlayer player = null;
    float ownYaw = 0f, ownPrevYaw = 0f;
    try {
      float scale = zoom == null ? 1f : zoom.bobScale();
      Object view = Minecraft.getMinecraft().getRenderViewEntity();
      if (scale != 1f && view instanceof EntityPlayer) {
        player = (EntityPlayer) view;
        ownYaw = player.cameraYaw;
        ownPrevYaw = player.prevCameraYaw;
        player.cameraYaw = ownYaw * scale;
        player.prevCameraYaw = ownPrevYaw * scale;
      }
      original.call(self, partialTicks);
    } finally {
      if (player != null) {
        player.cameraYaw = ownYaw;
        player.prevCameraYaw = ownPrevYaw;
      }
      if (zoom != null) zoom.bobEnd();
    }
  }
}