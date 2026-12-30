package dev.replay.mixin.play;

import java.util.Random;
import net.minecraft.client.particle.EffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EffectRenderer.class)
public interface EffectRendererAccessor {
  @Accessor("rand")
  Random play$rand();
}
