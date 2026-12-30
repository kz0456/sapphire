package dev.replay.mixin.record;

import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(World.class)
public interface WorldReader {
  @Accessor("rainingStrength")
  float record$rainingStrength();

  @Accessor("thunderingStrength")
  float record$thunderingStrength();
}
