package dev.replay.mixin.sound;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(SoundManager.class)
public interface SoundManagerAccessor {
  @Invoker("getNormalizedVolume")
  float sound$volume(ISound sound, SoundPoolEntry entry, SoundCategory category);

  @Accessor("loaded")
  boolean sound$ready();

  @Invoker("getNormalizedPitch")
  float sound$pitch(ISound sound, SoundPoolEntry entry);
}
