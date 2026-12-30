package dev.sui.mixin;

import java.util.Map;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Returns the map from a playing sound to its source name, for Sound Tweaks.
 */
@Mixin(SoundManager.class)
public interface SoundMixerSoundManagerAccess {
  @Accessor("invPlayingSounds")
  Map<ISound, String> sui$soundNames();
}
