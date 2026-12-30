package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.config.AnimationOptions;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hides and scales particles by name, as 1.7.10 spawns them by name in RenderGlobal.
 */
@Mixin(RenderGlobal.class)
public abstract class AnimationsParticleNamesMixin {
  @WrapMethod(method = "doSpawnParticle")
  private EntityFX sui$filterParticle(String name, double x, double y, double z, double vx, double vy, double vz,
      Operation<EntityFX> original) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2) return null;
    if (!AnimationOptions.particleEnabled(name)) return null;
    int count = ParticleMultiplierModule.count(name);
    if (count == 0) return null;
    EntityFX first = original.call(name, x, y, z, vx, vy, vz);
    // keep the original for callers that adjust its color or velocity, as each extra has its own lifetime
    for (int i = 1; first != null && i < count; i++) {
      original.call(name, x, y, z, vx, vy, vz);
    }
    return first;
  }
}
