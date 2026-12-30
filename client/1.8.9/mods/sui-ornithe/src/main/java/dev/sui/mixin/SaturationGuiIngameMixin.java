package dev.sui.mixin;

import dev.sui.feature.saturation.SaturationHud;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws saturation around vanilla's hunger icons.
 *
 * <p>The profiler sections mark where the hunger bar starts and ends.
 */
@Mixin(GuiIngame.class)
public abstract class SaturationGuiIngameMixin {
  @Inject(method = "renderPlayerStats", require = 0,
      at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V", args = "ldc=food", shift = At.Shift.AFTER))
  private void sui$saturationUnder(ScaledResolution res, CallbackInfo ci) {
    SaturationHud.beforeFood((Gui) (Object) this, res.getScaledWidth(), res.getScaledHeight());
  }

  // at the end of the method, as other mods rewrite the call of its "air" section
  // nothing drawn after the hunger row covers it
  @Inject(method = "renderPlayerStats", require = 0, at = @At("RETURN"))
  private void sui$saturationOver(ScaledResolution res, CallbackInfo ci) {
    SaturationHud.afterFood((Gui) (Object) this, res.getScaledWidth(), res.getScaledHeight());
  }
}
