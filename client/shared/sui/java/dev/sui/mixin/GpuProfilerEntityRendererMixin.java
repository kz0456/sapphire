package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.Profiler;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class GpuProfilerEntityRendererMixin {
  @Inject(method="updateCameraAndRender", at=@At("HEAD"), require=0) private void sui$frameBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.FRAME); }
  @Inject(method="updateCameraAndRender", at=@At("RETURN"), require=0) private void sui$frameEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.FRAME); }
  @Inject(method="renderRainSnow", at=@At("HEAD"), require=0) private void sui$weatherBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.WEATHER); }
  @Inject(method="renderRainSnow", at=@At("RETURN"), require=0) private void sui$weatherEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.WEATHER); }
  @WrapMethod(method = "renderHand(FI)V", require = 0)
  private void sui$profileHand(float partialTicks, int pass, Operation<Void> render) {
    Profiler.gpuBegin(Profiler.GpuPhase.HAND);
    try {
      render.call(partialTicks, pass);
    } finally {
      Profiler.gpuEnd(Profiler.GpuPhase.HAND);
    }
  }
}
