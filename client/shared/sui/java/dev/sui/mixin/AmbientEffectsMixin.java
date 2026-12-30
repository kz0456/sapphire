package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.multiplayer.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Reduces ambient effects for the "Fewer ambient effects" setting.
 *
 * <p>Every client tick, the game tries 1,000 random block positions around the player for effects such as drips, flames,
 * void particles and portal sparkles. This tries 100 instead, so they show up a tenth as often and cost a tenth of the
 * time.
 */
@Mixin(WorldClient.class)
public abstract class AmbientEffectsMixin {
  @ModifyConstant(method = "doVoidFogParticles", constant = @Constant(intValue = 1000), require = 0)
  private int sui$fewerAmbientEffects(int tries) {
    return GlobalOptions.fewerAmbientEffects ? 100 : tries;
  }
}
