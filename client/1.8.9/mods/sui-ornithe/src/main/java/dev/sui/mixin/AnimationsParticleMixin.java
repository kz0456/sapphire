package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.config.AnimationOptions;
import dev.sui.config.GlobalOptions;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityDiggingFX;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EffectRenderer.class)
public abstract class AnimationsParticleMixin {
  @WrapMethod(method = "spawnEffectParticle")
  private EntityFX sui$filterParticle(int id, double x, double y, double z, double vx, double vy, double vz, int[] arguments,
      Operation<EntityFX> original) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2) return null;
    EnumParticleTypes type = EnumParticleTypes.getParticleFromId(id);
    if (type != null && !AnimationOptions.particleEnabled(type)) return null;
    String name = type == null ? null : type.getParticleName();
    int count = ParticleMultiplierModule.count(name);
    if (count == 0) return null;
    EntityFX first = original.call(id, x, y, z, vx, vy, vz, arguments);
    // keep the original for callers that adjust its color or velocity, as each extra has its own lifetime
    for (int i = 1; first != null && i < count; i++) {
      original.call(id, x, y, z, vx, vy, vz, arguments);
    }
    return first;
  }

  @Inject(method = "addBlockDestroyEffects", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$filterBlockDestroy(BlockPos pos, IBlockState state, CallbackInfo ci) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2 || !GlobalOptions.animationEnabled("item_block_break")) ci.cancel();
  }

  @WrapMethod(method = "addBlockHitEffects")
  private void sui$filterBlockHit(BlockPos pos, EnumFacing side, Operation<Void> original) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2 || !GlobalOptions.animationEnabled("item_block_break")) return;
    int count = ParticleMultiplierModule.count("blockcrack");
    for (int i = 0; i < count; i++) original.call(pos, side);
  }

  // mining bypasses the particle factory, so single chips are scaled for fractional amounts to work on one block
  @WrapOperation(method = "addBlockDestroyEffects",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/EffectRenderer;addEffect(Lnet/minecraft/client/particle/EntityFX;)V"))
  private void sui$debris(EffectRenderer renderer, EntityFX fx, Operation<Void> original,
      @Local(argsOnly = true) IBlockState state) {
    int count = ParticleMultiplierModule.count("blockcrack");
    if (count > 0) original.call(renderer, fx);
    for (int i = 1; i < count; i++) {
      double x = fx.posX, y = fx.posY, z = fx.posZ;
      double vx = x - Math.floor(x) - 0.5, vy = y - Math.floor(y) - 0.5, vz = z - Math.floor(z) - 0.5;
      EntityFX extra = new EntityDiggingFX.Factory().getEntityFX(EnumParticleTypes.BLOCK_CRACK.getParticleID(),
          fx.worldObj, x, y, z, vx, vy, vz, Block.getStateId(state));
      original.call(renderer, extra);
    }
  }
}
