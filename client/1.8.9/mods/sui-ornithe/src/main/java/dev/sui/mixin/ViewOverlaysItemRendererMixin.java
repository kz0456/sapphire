package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Changes the invisible arm, the underwater texture, the flames on screen and the view inside a block.
 */
@Mixin(ItemRenderer.class)
public abstract class ViewOverlaysItemRendererMixin {
  @ModifyExpressionValue(method = {"renderPlayerArms", "renderItemInFirstPerson"},
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;isInvisible()Z"),
      require = 0)
  private boolean sui$armWhileInvisible(boolean invisible) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? invisible : module.armPassSeesInvisible(invisible);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks arm", error);
      return invisible;
    }
  }

  @Inject(method = "renderWaterOverlayTexture", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$waterTexture(float partialTicks, CallbackInfo ci) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null && module.skipWaterTexture()) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks water", error);
    }
  }

  @Inject(method = "renderFireInFirstPerson", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$flamesShown(float partialTicks, CallbackInfo ci) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null && module.skipFlames()) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks fire", error);
    }
  }

  @ModifyArg(method = "renderFireInFirstPerson",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V", ordinal = 0),
      index = 3, require = 0)
  private float sui$flameAlpha(float alpha) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? alpha : module.flameAlpha(alpha);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks fire", error);
      return alpha;
    }
  }

  @ModifyArg(method = "renderFireInFirstPerson",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V"),
      index = 1, require = 0)
  private float sui$flameHeight(float y) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? y : module.flameHeight(y);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks fire", error);
      return y;
    }
  }

  @WrapOperation(method = "renderBlockInHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V", ordinal = 0),
      require = 0)
  private void sui$blockShade(float red, float green, float blue, float alpha, Operation<Void> original) {
    float r = red, g = green, b = blue;
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null) {
        r = module.blockShade(red);
        g = module.blockShade(green);
        b = module.blockShade(blue);
      }
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks block view", error);
      r = red; g = green; b = blue;
    }
    original.call(r, g, b, alpha);
  }
}
