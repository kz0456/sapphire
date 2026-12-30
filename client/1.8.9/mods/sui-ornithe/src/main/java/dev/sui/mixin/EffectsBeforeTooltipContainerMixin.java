package dev.sui.mixin;

import dev.sui.gui.EffectsBeforeTooltip;
import net.minecraft.client.gui.inventory.GuiContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the potion effect list of an inventory right before the tooltip (see {@link EffectsBeforeTooltip}).
 */
@Mixin(GuiContainer.class)
public abstract class EffectsBeforeTooltipContainerMixin {
  @Inject(method = "drawScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;popMatrix()V", shift = At.Shift.AFTER), require = 0)
  private void sui$effectsBeforeTooltip(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
    Object self = this;
    if (self instanceof EffectsBeforeTooltip) {
      try {
        ((EffectsBeforeTooltip) self).sui$drawEffectsBeforeTooltip();
      } catch (Throwable error) {
        dev.sui.Sui.reportOnce("inventory effects", error);
      }
    }
  }
}
