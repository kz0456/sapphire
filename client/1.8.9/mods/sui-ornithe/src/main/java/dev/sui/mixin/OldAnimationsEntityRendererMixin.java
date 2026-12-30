package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.oldanimations.OldAnimationsHooks;
import dev.sui.feature.oldanimations.OldAnimationsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the camera height and damage timing of Old Animations.
 */
@Mixin(EntityRenderer.class)
public abstract class OldAnimationsEntityRendererMixin {
  @ModifyArg(method = "hurtCameraEffect", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/util/MathHelper;sin(F)F"), index = 0, require = 1)
  private float sui$oldHurtPhase(float phase) {
    OldAnimationsModule module = OldAnimationsModule.active();
    if (module == null || !module.hurtCameraShake.get()) return phase;
    // recover the fourth root before stretching the timing, and keep the original float rounding before sine
    float time = (float) Math.sqrt(Math.sqrt(phase / Math.PI));
    time /= 1.15F;
    return (float) (time * time * time * time * Math.PI);
  }

  @Inject(method = "updateRenderer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;updateEquippedItem()V"), require = 0)
  private void sui$oldEyeTick(CallbackInfo ci) {
    try { OldAnimationsHooks.tickEyeHeight(Minecraft.getMinecraft()); } catch (Throwable ignored) { }
  }

  @ModifyExpressionValue(method = {"orientCamera", "renderWorldDirections"},
      at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getEyeHeight()F"), require = 0)
  private float sui$oldEyeHeight(float original, @Local(argsOnly = true) float partialTicks) {
    try { return OldAnimationsHooks.smoothEyeHeight(original, partialTicks); } catch (Throwable ignored) { return original; }
  }
}
