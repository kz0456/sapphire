package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.particle.EffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EffectRenderer.class)
public abstract class HitParticleMixin {
  @Inject(method = "addBlockHitEffects", at = @At("HEAD"))
  private void record$hit(int x, int y, int z, int side, CallbackInfo ci) {
    RecordHooks.hitParticle(x, y, z, side);
  }
}
