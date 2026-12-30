package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.replay.play.PlayHooks;
import dev.sapphire.replay.ReplayState;
import java.util.Random;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityMixin {
  /**
   * Returns a random source that gives the same results in every playback.
   */
  @ModifyExpressionValue(method = "<init>*", remap = false, at = @At(value = "NEW", target = "()Ljava/util/Random;", remap = false), require = 0)
  private Random play$sameEachTime(Random random) {
    if (ReplayState.scene) random.setSeed(PlayHooks.nextSeed());
    return random;
  }
}
