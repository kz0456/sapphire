package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.config.AnimationOptions;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFirework;
import net.minecraft.util.EnumParticleTypes;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Scales the number of sparks.
 *
 * <p>The starter still plays its sound once, and each trail belongs to its own spark.
 */
@Mixin(EntityFirework.StarterFX.class)
public abstract class FireworkParticlesMixin {
  @WrapMethod(method = "createParticle")
  private void sui$sparks(double x, double y, double z, double vx, double vy, double vz, int[] colours,
      int[] fade, boolean trail, boolean twinkle, Operation<Void> original) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2 || !AnimationOptions.particleEnabled(EnumParticleTypes.FIREWORKS_SPARK)) return;
    int count = ParticleMultiplierModule.count("fireworksSpark");
    for (int i = 0; i < count; i++) {
      double scale = i == 0 ? 1.0 : 1.0 - 0.05 * i;
      original.call(x, y, z, vx * scale, vy * scale, vz * scale, colours, fade, trail, twinkle);
    }
  }
}
