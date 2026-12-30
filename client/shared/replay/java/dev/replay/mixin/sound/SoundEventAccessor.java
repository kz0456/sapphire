package dev.replay.mixin.sound;

import java.util.Random;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundEventAccessorComposite.class)
public interface SoundEventAccessor {
  @Accessor("rnd")
  Random sound$random();
}
