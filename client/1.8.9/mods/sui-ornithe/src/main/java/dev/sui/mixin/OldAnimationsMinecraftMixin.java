package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.feature.oldanimations.OldAnimationsHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows using items while mining, for block hitting, and always swinging.
 */
@Mixin(Minecraft.class)
public abstract class OldAnimationsMinecraftMixin {
  @Shadow private int leftClickCounter;
  @Unique private boolean sui$attackedThisTick;

  @Inject(method = "runTick", at = @At("HEAD"))
  private void sui$beginInputTick(CallbackInfo ci) {
    sui$attackedThisTick = false;
  }

  @ModifyExpressionValue(method = "rightClickMouse",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;getIsHittingBlock()Z"), require = 0)
  private boolean sui$oldUseWhileMining(boolean original) {
    return original && (sui$attackedThisTick || OldAnimationsHooks.hittingBlockForUse());
  }

  @Inject(method = "sendClickBlockToController", at = @At("HEAD"), require = 0)
  private void sui$oldBlockHitSwing(boolean holdingAttack, CallbackInfo ci) {
    try {
      Minecraft mc = (Minecraft) (Object) this;
      if (mc.thePlayer == null) return;
      OldAnimationsHooks.blockHitSwing(mc, holdingAttack, leftClickCounter, ((OldAnimationsLivingBaseInvoker) (Object) mc.thePlayer).sui$armSwingEnd());
    } catch (Throwable ignored) { }
  }

  @Inject(method = "clickMouse", at = @At("HEAD"), require = 0)
  private void sui$oldAlwaysSwing(CallbackInfo ci) {
    sui$attackedThisTick = true;
    try {
      Minecraft mc = (Minecraft) (Object) this;
      if (mc.thePlayer == null) return;
      OldAnimationsHooks.alwaysSwing(mc, ((OldAnimationsLivingBaseInvoker) (Object) mc.thePlayer).sui$armSwingEnd());
    } catch (Throwable ignored) { }
  }
}
