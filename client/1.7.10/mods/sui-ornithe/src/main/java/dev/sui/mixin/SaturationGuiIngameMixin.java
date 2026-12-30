package dev.sui.mixin;

import dev.sui.feature.saturation.SaturationHud;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws saturation around vanilla's hunger icons.
 *
 * <p>1.7.10 draws the bars in renderIcons.
 */
@Mixin(GuiIngame.class)
public abstract class SaturationGuiIngameMixin {
  @Inject(method = "renderIcons", require = 0,
      at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V", args = "ldc=food", shift = At.Shift.AFTER))
  private void sui$saturationUnder(int width, int height, CallbackInfo ci) {
    SaturationHud.beforeFood((Gui) (Object) this, width, height);
  }

  // at the end of the method, as other mods rewrite the call of its "air" section
  // nothing drawn after the hunger row covers it
  @Inject(method = "renderIcons", require = 0, at = @At("RETURN"))
  private void sui$saturationOver(int width, int height, CallbackInfo ci) {
    SaturationHud.afterFood((Gui) (Object) this, width, height);
  }
}
