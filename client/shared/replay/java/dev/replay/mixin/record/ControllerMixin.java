package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerControllerMP.class)
public abstract class ControllerMixin {
  @WrapOperation(method = "onPlayerDamageBlock", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/audio/SoundHandler;playSound(Lnet/minecraft/client/audio/ISound;)V"))
  private void record$dig(SoundHandler sounds, ISound sound, Operation<Void> original) {
    RecordHooks.ownSound(sound);
    original.call(sounds, sound);
  }

  @Inject(method = "attackEntity", at = @At("HEAD"))
  private void record$attack(EntityPlayer player, Entity target, CallbackInfo ci) {
    RecordHooks.attack(target);
  }
}
