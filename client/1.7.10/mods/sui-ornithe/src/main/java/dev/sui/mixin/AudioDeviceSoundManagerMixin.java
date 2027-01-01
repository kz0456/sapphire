package dev.sui.mixin;

import dev.sui.feature.audio.AudioDevices;
import net.minecraft.client.audio.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the sound follow its device.
 */
@Mixin(SoundManager.class)
public abstract class AudioDeviceSoundManagerMixin implements AudioDevices.Loaded {
  @Shadow private boolean loaded;

  @Inject(method = "loadSoundSystem", at = @At("HEAD"))
  private void sui$watchDevices(CallbackInfo ci) {
    AudioDevices.watch((SoundManager) (Object) this);
  }

  @Override
  public boolean sui$loaded() {
    return loaded;
  }
}
