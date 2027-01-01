package dev.sui.mixin;

import dev.sui.config.FpsContexts;
import dev.sui.sapphire.Opening;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Limits the frame rate while the window is in the background, except while the game opens.
 *
 * <p>Runs at the start of the method and at priority 900, before Dynamic FPS, whose answer at the same place would
 * otherwise end the method. That mod keeps its idle handling and its volume changes.
 */
@Mixin(value = Minecraft.class, priority = 900)
public abstract class UnfocusedFpsMixin {
  @Inject(method = "getLimitFramerate", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$backgroundLimit(CallbackInfoReturnable<Integer> cir) {
    try {
      if (Display.isActive()) return;
      Minecraft mc = (Minecraft) (Object) this;
      // what the game answers with focus: the menu rate on screens outside a world, the Max Framerate setting otherwise
      int own = mc.theWorld == null && mc.currentScreen != null ? FpsContexts.menu(mc) : mc.gameSettings.limitFramerate;
      cir.setReturnValue(Opening.running() ? own : FpsContexts.background(own));
    } catch (Throwable ignored) {
      // keep the normal limit
    }
  }
}
