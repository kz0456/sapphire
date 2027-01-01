package dev.sui.mixin;

import dev.sui.Profiler;
import dev.sui.StallLog;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the start and end of frames and ticks for the stall log, and runs the client thread's work for the menu
 * background and the logo.
 */
@Mixin(Minecraft.class)
public abstract class StallLogMinecraftMixin {
  @Inject(method = "runGameLoop", at = @At("HEAD"), require = 0)
  private void sui$stallFrame(CallbackInfo ci) {
    StallLog.frame();
    Profiler.frame();
    dev.sui.gui.CustomBackground.frame();
    dev.sui.gui.Emblem.frame();
  }

  @Inject(method = "runTick", at = @At("HEAD"), require = 0)
  private void sui$stallTick(CallbackInfo ci) {
    StallLog.tick();
  }
}
