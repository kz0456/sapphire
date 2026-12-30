package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityFX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns off particle collisions for the "Particle collisions" setting.
 *
 * <p>A new particle gets the game's own no-clip flag, so it moves without checking for blocks and passes through them.
 * This applies to particles created after the setting changes.
 */
@Mixin(EffectRenderer.class)
public abstract class ParticleCollisionsMixin {
  @Inject(method = "addEffect", at = @At("HEAD"), require = 0)
  private void sui$noParticleCollisions(EntityFX particle, CallbackInfo ci) {
    if (!GlobalOptions.particleCollisions && particle != null) particle.noClip = true;
  }
}
