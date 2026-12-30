package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Changes the strength of the portal swirl and the pumpkin mask.
 */
@Mixin(GuiIngame.class)
public abstract class ViewOverlaysGuiIngameMixin {
  @Inject(method = "renderPortal", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$portalShown(float timeInPortal, ScaledResolution resolution, CallbackInfo ci) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null && module.skipPortal()) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks portal", error);
    }
  }

  @ModifyArg(method = "renderPortal",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V", ordinal = 0),
      index = 3, require = 0)
  private float sui$portalAlpha(float alpha) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? alpha : module.portalAlpha(alpha);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks portal", error);
      return alpha;
    }
  }

  @Inject(method = "renderPumpkinOverlay", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$pumpkinShown(ScaledResolution resolution, CallbackInfo ci) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null && module.skipPumpkin()) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks pumpkin", error);
    }
  }

  @ModifyArg(method = "renderPumpkinOverlay",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V", ordinal = 0),
      index = 3, require = 0)
  private float sui$pumpkinAlpha(float alpha) {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      return module == null ? alpha : module.pumpkinAlpha(alpha);
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks pumpkin", error);
      return alpha;
    }
  }
}
