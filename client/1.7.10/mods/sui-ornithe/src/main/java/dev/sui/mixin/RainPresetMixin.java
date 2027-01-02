package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.client.renderer.EntityRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hands the preset of Particle Multiplier to the game for rain splashes.
 */
@Mixin(EntityRenderer.class)
public abstract class RainPresetMixin {
  @ModifyExpressionValue(method = "addRainParticles", require = 0,
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;particleSetting:I", opcode = Opcodes.GETFIELD))
  private int sui$preset(int level) {
    return ParticleMultiplierModule.level(level);
  }
}
