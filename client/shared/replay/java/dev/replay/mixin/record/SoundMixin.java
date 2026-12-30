package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundHandler.class)
public abstract class SoundMixin {
  @Inject(method = "playSound", at = @At("HEAD"))
  private void record$sound(ISound sound, CallbackInfo ci) {
    RecordHooks.sound(sound);
  }
}
