package dev.sui.mixin;

import dev.sui.config.FpsContexts;
import dev.sui.config.FrameRateLimit;
import dev.sui.config.GlobalOptions;
import dev.sui.gui.PacedScreen;
import dev.sui.sapphire.Opening;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the frame rate limits per screen, see {@link FpsContexts}.
 *
 * <p>A priority of 2000 puts this after the other hooks for the limit, such as Sapphire's unfocused limit and Dynamic FPS,
 * so this one decides while the window has focus and while the game opens. It does nothing in the background.
 */
@Mixin(value = Minecraft.class, priority = 2000)
public abstract class FpsContextMixin {
  @Inject(method = "getLimitFramerate", at = @At("RETURN"), cancellable = true, require = 0)
  private void sui$screenFpsCap(CallbackInfoReturnable<Integer> cir) {
    try {
      Minecraft mc = (Minecraft) (Object) this;
      if (mc.currentScreen instanceof PacedScreen && ((PacedScreen) mc.currentScreen).working()) {
        cir.setReturnValue(FrameRateLimit.UNLIMITED);
        return;
      }
      if (!Display.isActive() && !Opening.running()) {
        // menus keep their rate in the background on 1.7.10 if there is no unfocused limit, instead of Minecraft's 30
        if (!GlobalOptions.unfocusedLimit && mc.theWorld == null && mc.currentScreen != null && cir.getReturnValue() == 30)
          cir.setReturnValue(FpsContexts.menu(mc));
        return;
      }
      int cap = FpsContexts.cap(mc);
      if (cap > 0) {
        cir.setReturnValue(cap);
      } else if (mc.theWorld == null && mc.currentScreen != null && cir.getReturnValue() == 30) {
        // Minecraft's own 30 FPS for screens outside a world, see FpsContexts.outsideWorld
        cir.setReturnValue(FpsContexts.outsideWorld(mc));
      }
    } catch (Throwable ignored) {
      // keep the normal limit
    }
  }
}
