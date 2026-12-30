package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.particle.EntityRainFX;
import net.minecraft.client.particle.EntitySmokeFX;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides rain splashes and steam, which 1.7 adds in the same loop that chooses where to play rain sounds.
 */
@Mixin(EntityRenderer.class)
public abstract class RainParticlesMixin {
  @WrapOperation(method = "addRainParticles",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/EffectRenderer;addEffect(Lnet/minecraft/client/particle/EntityFX;)V"))
  private void sui$rainDrops(EffectRenderer renderer, EntityFX fx, Operation<Void> original) {
    boolean steam = fx instanceof EntitySmokeFX;
    int count = ParticleMultiplierModule.count(steam ? "smoke" : "splash");
    if (count > 0) original.call(renderer, fx);
    for (int i = 1; i < count; i++) {
      EntityFX extra = steam ? new EntitySmokeFX(fx.worldObj, fx.posX, fx.posY, fx.posZ, 0, 0, 0)
          : new EntityRainFX(fx.worldObj, fx.posX, fx.posY, fx.posZ);
      original.call(renderer, extra);
    }
  }
}
