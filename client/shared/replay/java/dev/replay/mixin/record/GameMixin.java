package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class GameMixin {
  @Shadow private Timer timer;

  @Inject(method = "runGameLoop", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Timer;updateTimer()V", shift = At.Shift.AFTER))
  private void record$timer(CallbackInfo ci) {
    RecordHooks.timer(this.timer.elapsedTicks, this.timer.renderPartialTicks);
  }

  @Inject(method = "runTick", at = @At("HEAD"))
  private void record$tickStart(CallbackInfo ci) {
    RecordHooks.tickStart();
  }

  @Inject(method = "runTick", at = @At("RETURN"))
  private void record$tickEnd(CallbackInfo ci) {
    RecordHooks.tickEnd();
  }

  @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
  private void record$left(WorldClient world, String message, CallbackInfo ci) {
    if (world == null) RecordHooks.worldLeft();
  }
}
