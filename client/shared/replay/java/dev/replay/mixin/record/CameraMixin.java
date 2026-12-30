package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class CameraMixin {
  @Shadow private float thirdPersonDistance;
  @Shadow private float thirdPersonDistanceTemp;

  @Shadow
  private float getFOVModifier(float partialTicks, boolean world) {
    throw new AssertionError();
  }

  @Inject(method = "renderWorld", at = @At("HEAD"))
  private void record$frame(float partialTicks, long until, CallbackInfo ci) {
    RecordHooks.frame(partialTicks);
  }

  @ModifyExpressionValue(method = "setupCameraTransform", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/EntityRenderer;getFOVModifier(FZ)F"))
  private float record$fov(float used) {
    RecordHooks.fov(used);
    return used;
  }

  @WrapMethod(method = "getFOVModifier")
  private float record$handFov(float partialTicks, boolean world, Operation<Float> original) {
    float used = original.call(partialTicks, world);
    if (!world) RecordHooks.handFov(used);
    return used;
  }

  /**
   * Records the walking bob.
   *
   * <p>Zoom calms the bob by lending the player less of it.
   */
  @Inject(method = "setupViewBobbing", at = @At("HEAD"))
  private void record$bob(float partialTicks, CallbackInfo ci) {
    EntityPlayer player = Minecraft.getMinecraft().thePlayer;
    if (player != null) RecordHooks.bob(player.cameraYaw);
  }

  /**
   * Records the camera.
   *
   * <p>This is the last call in the method. Freelook has given the player its own direction by then and takes it back
   * afterwards.
   */
  @Inject(method = "orientCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;hasCloudFog(DDDF)Z"))
  private void record$camera(float partialTicks, CallbackInfo ci) {
    // the hand is drawn later, but its zoom belongs to this picture. record$handFov listens for it
    if (RecordHooks.cameraDue()) getFOVModifier(partialTicks, false);
    RecordHooks.camera(partialTicks, thirdPersonDistanceTemp + (thirdPersonDistance - thirdPersonDistanceTemp) * partialTicks);
  }
}
