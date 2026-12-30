package dev.replay.mixin.sound;

import dev.replay.api.Clip;
import dev.replay.play.PlayScene;
import dev.replay.sound.SoundLookup;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the clip's volumes in the preview.
 *
 * <p>An export applies them while mixing.
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
  @Inject(method = "getNormalizedVolume", at = @At("RETURN"), cancellable = true)
  private void sound$clip(ISound sound, SoundPoolEntry entry, SoundCategory category, CallbackInfoReturnable<Float> cir) {
    if (!ReplayState.scene || ReplayState.exporting) return;
    Clip clip = PlayScene.clip;
    if (clip == null || category == null) return;
    float share = clip.volume * clip.volume(SoundLookup.group(category, SoundLookup.placed(sound)));
    if (share != 1) cir.setReturnValue(cir.getReturnValueF() * share);
  }
}
