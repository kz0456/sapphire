package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.replay.play.PlayHooks;
import dev.sapphire.replay.ReplayState;
import java.util.Random;
import net.minecraft.client.multiplayer.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WorldClient.class, priority = 2000)
public abstract class WorldClientMixin {
  /**
   * Makes torches and other blocks smoke the same way in every playback of a tick.
   */
  @ModifyExpressionValue(method = "doVoidFogParticles", at = @At(value = "NEW", target = "()Ljava/util/Random;", remap = false), require = 0)
  private Random play$sameEachTime(Random random) {
    if (ReplayState.scene) random.setSeed(PlayHooks.seed);
    return random;
  }
}
