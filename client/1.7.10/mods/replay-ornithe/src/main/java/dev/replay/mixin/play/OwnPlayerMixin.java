package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.entity.EntityPlayerSP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skips the step, bite and portal effects of the own player, which are already in the recording.
 */
@Mixin(value = EntityPlayerSP.class, priority = 2000)
public abstract class OwnPlayerMixin {
  @WrapMethod(method = "playSound")
  private void play$ownSound(String name, float volume, float pitch, Operation<Void> original) {
    if (!ReplayState.active) original.call(name, volume, pitch);
  }

  @WrapOperation(method = "onLivingUpdate", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/audio/SoundHandler;playSound(Lnet/minecraft/client/audio/ISound;)V"))
  private void play$portal(SoundHandler sounds, ISound sound, Operation<Void> original) {
    if (!ReplayState.active) original.call(sounds, sound);
  }
}
