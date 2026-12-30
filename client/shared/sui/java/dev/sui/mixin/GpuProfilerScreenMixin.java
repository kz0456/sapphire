package dev.sui.mixin;

import dev.sui.Profiler;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Measures the actual screen, including those that never call {@code GuiScreen.drawScreen}.
 */
@Mixin(EntityRenderer.class)
public abstract class GpuProfilerScreenMixin {
  @Inject(method = "updateCameraAndRender", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/gui/GuiScreen;drawScreen(IIF)V"))
  private void sui$beginScreen(CallbackInfo ci) {
    Profiler.gpuBegin(Profiler.GpuPhase.SCREEN);
  }

  @Inject(method = "updateCameraAndRender", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/gui/GuiScreen;drawScreen(IIF)V", shift = At.Shift.AFTER))
  private void sui$endScreen(CallbackInfo ci) {
    Profiler.gpuEnd(Profiler.GpuPhase.SCREEN);
  }
}
