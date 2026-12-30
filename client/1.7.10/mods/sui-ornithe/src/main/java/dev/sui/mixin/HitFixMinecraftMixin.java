package dev.sui.mixin;

import dev.sui.feature.hitfix.HitFixModule;
import net.minecraft.client.Minecraft;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs HitFix where its Forge events would be: at the start of a client tick (before "gui") and of a rendered frame
 * (before "gameRenderer").
 */
@Mixin(Minecraft.class)
public abstract class HitFixMinecraftMixin {
  @Inject(method = "runGameLoop", at = @At(value = "INVOKE_STRING",
      target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V",
      args = "ldc=gameRenderer"), require = 1)
  private void sui$hitFixFrame(CallbackInfo ci) {
    HitFixModule.applyWaitingPackets(true);
  }

  @Inject(method = "runTick", at = @At(value = "INVOKE_STRING",
      target = "Lnet/minecraft/profiler/Profiler;startSection(Ljava/lang/String;)V",
      args = "ldc=gui"), require = 1)
  private void sui$hitFixTick(CallbackInfo ci) {
    HitFixModule.startTick();
    HitFixModule.applyWaitingPackets(false);
  }

  /**
   * Applies packets as they arrive during the frame rate cap's wait (see {@link HitFixModule#frameLimit}).
   */
  @WrapOperation(method = "runGameLoop", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;sync(I)V", remap = false), require = 1)
  private void sui$hitFixWait(int fps, Operation<Void> original) {
    if (!HitFixModule.frameLimit(fps)) original.call(fps);
  }
}
