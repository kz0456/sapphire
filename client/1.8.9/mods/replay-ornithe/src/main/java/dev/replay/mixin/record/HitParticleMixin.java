package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EffectRenderer.class)
public abstract class HitParticleMixin {
  @Inject(method = "addBlockHitEffects", at = @At("HEAD"))
  private void record$hit(BlockPos at, EnumFacing side, CallbackInfo ci) {
    RecordHooks.hitParticle(at.getX(), at.getY(), at.getZ(), side.getIndex());
  }
}
