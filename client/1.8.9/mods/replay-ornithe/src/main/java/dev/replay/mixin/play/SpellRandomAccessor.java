package dev.replay.mixin.play;

import java.util.Random;
import net.minecraft.client.particle.EntitySpellParticleFX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes the random source that all potion swirls share.
 */
@Mixin(EntitySpellParticleFX.class)
public interface SpellRandomAccessor {
  @Accessor("RANDOM")
  static Random play$random() {
    throw new AssertionError();
  }
}
