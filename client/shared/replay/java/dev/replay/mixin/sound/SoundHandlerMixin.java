package dev.replay.mixin.sound;

import dev.replay.play.PlayHooks;
import dev.replay.sound.SoundLog;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silences seeks and sends the sounds of an export to its log.
 *
 * <p>Runs before every other hook, so that nobody notes a sound which is not played.
 */
@Mixin(value = SoundHandler.class, priority = 500)
public abstract class SoundHandlerMixin {
  @Inject(method = "playSound", at = @At("HEAD"), cancellable = true)
  private void sound$play(ISound sound, CallbackInfo ci) {
    if (SoundLog.take(sound, 0) || PlayHooks.silent()) ci.cancel();
  }

  @Inject(method = "playDelayedSound", at = @At("HEAD"), cancellable = true)
  private void sound$play(ISound sound, int delay, CallbackInfo ci) {
    if (SoundLog.take(sound, delay) || PlayHooks.silent()) ci.cancel();
  }

  @Inject(method = "stopSound", at = @At("HEAD"))
  private void sound$stop(ISound sound, CallbackInfo ci) {
    SoundLog.stop(sound);
  }

  @Inject(method = "stopSounds", at = @At("HEAD"))
  private void sound$stopAll(CallbackInfo ci) {
    SoundLog.stop(null);
  }

  @Inject(method = "update", at = @At("HEAD"))
  private void sound$tick(CallbackInfo ci) {
    SoundLog.tick();
  }
}
