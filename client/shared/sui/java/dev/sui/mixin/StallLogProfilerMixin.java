package dev.sui.mixin;

import dev.sui.StallLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Measures the outer parts of the game loop for the stall log.
 *
 * <p>The game names every part for its own profiler.
 */
@Mixin(net.minecraft.profiler.Profiler.class)
public abstract class StallLogProfilerMixin {
  @Inject(method = "startSection", at = @At("HEAD"), require = 0)
  private void sui$stallBegin(String name, CallbackInfo ci) {
    StallLog.begin(name);
  }

  @Inject(method = "endSection", at = @At("HEAD"), require = 0)
  private void sui$stallEnd(CallbackInfo ci) {
    StallLog.end();
  }
}
