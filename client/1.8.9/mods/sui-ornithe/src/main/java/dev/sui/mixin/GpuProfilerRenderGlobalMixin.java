package dev.sui.mixin;

import dev.sui.Profiler;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.util.EnumWorldBlockLayer;

@Mixin(RenderGlobal.class)
public abstract class GpuProfilerRenderGlobalMixin {
  @Inject(method = "renderBlockLayer", at = @At("HEAD"), require = 0)
  private void sui$terrainBegin(EnumWorldBlockLayer layer, double partialTicks, int pass, net.minecraft.entity.Entity entity, CallbackInfoReturnable<Integer> cir) { Profiler.gpuBegin(sui$layer(layer)); }

  @Inject(method = "renderBlockLayer", at = @At("RETURN"), require = 0)
  private void sui$terrainEnd(EnumWorldBlockLayer layer, double partialTicks, int pass, net.minecraft.entity.Entity entity, CallbackInfoReturnable<Integer> cir) { Profiler.gpuEnd(sui$layer(layer)); }

  private static Profiler.GpuPhase sui$layer(EnumWorldBlockLayer layer) {
    if (layer == EnumWorldBlockLayer.TRANSLUCENT) return Profiler.GpuPhase.TERRAIN_TRANSLUCENT;
    if (layer == EnumWorldBlockLayer.CUTOUT || layer == EnumWorldBlockLayer.CUTOUT_MIPPED) return Profiler.GpuPhase.TERRAIN_CUTOUT;
    return Profiler.GpuPhase.TERRAIN_SOLID;
  }

  @Inject(method = "renderSky", at = @At("HEAD"), require = 0) private void sui$skyBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.SKY); }
  @Inject(method = "renderSky", at = @At("RETURN"), require = 0) private void sui$skyEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.SKY); }
  @Inject(method = "renderClouds", at = @At("HEAD"), require = 0) private void sui$cloudsBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.CLOUDS); }
  @Inject(method = "renderClouds", at = @At("RETURN"), require = 0) private void sui$cloudsEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.CLOUDS); }
  @Inject(method = "drawSelectionBox", at = @At("HEAD"), require = 0) private void sui$outlineBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.BLOCK_OUTLINE); }
  @Inject(method = "drawSelectionBox", at = @At("RETURN"), require = 0) private void sui$outlineEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.BLOCK_OUTLINE); }

  @Inject(method = "renderEntities", at = @At("HEAD"), require = 0)
  private void sui$entitiesBegin(CallbackInfo ci) { Profiler.gpuBegin(Profiler.GpuPhase.ENTITIES); }

  @Inject(method = "renderEntities", at = @At("RETURN"), require = 0)
  private void sui$entitiesEnd(CallbackInfo ci) { Profiler.gpuEnd(Profiler.GpuPhase.TILE_ENTITIES); Profiler.gpuEnd(Profiler.GpuPhase.ENTITIES); }
}
