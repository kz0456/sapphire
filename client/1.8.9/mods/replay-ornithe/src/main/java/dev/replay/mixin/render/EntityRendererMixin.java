package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.api.CameraPose;
import dev.replay.render.Scene;
import dev.replay.v.TurnedView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies the camera of the replay picture.
 */
@Mixin(value = EntityRenderer.class, priority = 2000)
public abstract class EntityRendererMixin {
  @Shadow private Minecraft mc;
  @Shadow private boolean cloudFog;
  @Shadow private float thirdPersonDistance;
  @Shadow private float thirdPersonDistanceTemp;
  @Unique private boolean replay$handPass;

  @WrapMethod(method = "getFOVModifier")
  private float replay$fov(float partialTicks, boolean useFOVSetting, Operation<Float> original) {
    float fov = useFOVSetting ? Scene.fov() : Scene.handFov();
    return fov > 0 ? fov : original.call(partialTicks, useFOVSetting);
  }

  @WrapMethod(method = "orientCamera")
  private void replay$camera(float partialTicks, Operation<Void> original) {
    CameraPose pose = Scene.view == null ? null : Scene.pose;
    if (pose == null) {
      Entity turned = TurnedView.begin(mc.getRenderViewEntity());
      float distance = thirdPersonDistance, before = thirdPersonDistanceTemp, orbit = Scene.orbit();
      if (orbit > 0) thirdPersonDistance = thirdPersonDistanceTemp = orbit;
      try {
        original.call(partialTicks);
      } finally {
        thirdPersonDistance = distance;
        thirdPersonDistanceTemp = before;
        TurnedView.end(turned);
      }
      return;
    }
    GlStateManager.rotate(pose.roll, 0, 0, 1);
    GlStateManager.translate(0, 0, -0.1F);
    GlStateManager.rotate(pose.pitch, 1, 0, 0);
    GlStateManager.rotate(pose.yaw + 180, 0, 1, 0);
    GlStateManager.translate(0, -mc.getRenderViewEntity().getEyeHeight(), 0);
    cloudFog = mc.renderGlobal.hasCloudFog(pose.x, pose.y, pose.z, partialTicks);
  }

  @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/ActiveRenderInfo;updateRenderInfo(Lnet/minecraft/entity/player/EntityPlayer;Z)V"))
  private void replay$renderInfo(EntityPlayer player, boolean front, Operation<Void> original) {
    Entity view = Scene.view != null && Scene.pose != null ? mc.getRenderViewEntity() : player;
    Entity turned = TurnedView.begin(view);
    try {
      original.call(view, front);
    } finally {
      TurnedView.end(turned);
    }
  }

  @WrapMethod(method = "renderHand")
  private void replay$hand(float partialTicks, int pass, Operation<Void> original) {
    if (Scene.view != null && Scene.pose != null) return;
    replay$handPass = true;
    try {
      original.call(partialTicks, pass);
    } finally {
      replay$handPass = false;
    }
  }

  /**
   * Calms the view bobbing like Zoom did.
   */
  @WrapMethod(method = "setupViewBobbing")
  private void replay$bob(float partialTicks, Operation<Void> original) {
    float share = Scene.bob(replay$handPass);
    EntityPlayer player = mc.thePlayer;
    if (share == 1 || player == null) {
      original.call(partialTicks);
      return;
    }
    float now = player.cameraYaw, before = player.prevCameraYaw;
    player.cameraYaw = now * share;
    player.prevCameraYaw = before * share;
    try {
      original.call(partialTicks);
    } finally {
      player.cameraYaw = now;
      player.prevCameraYaw = before;
    }
  }
}
