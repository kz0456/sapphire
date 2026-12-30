package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.config.GlobalOptions;
import dev.sui.feature.particles.ParticleMultiplierModule;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityDiggingFX;
import net.minecraft.client.particle.EntityFX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EffectRenderer.class)
public abstract class AnimationsParticleMixin {
  @Inject(method = "addBlockDestroyEffects", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$filterBlockDestroy(int x, int y, int z, Block block, int metadata, CallbackInfo ci) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2 || !GlobalOptions.animationEnabled("item_block_break")) ci.cancel();
  }

  @WrapMethod(method = "addBlockHitEffects")
  private void sui$filterBlockHit(int x, int y, int z, int side, Operation<Void> original) {
    if (Minecraft.getMinecraft().gameSettings.particleSetting == 2 || !GlobalOptions.animationEnabled("item_block_break")) return;
    int count = ParticleMultiplierModule.count("blockcrack");
    for (int i = 0; i < count; i++) original.call(x, y, z, side);
  }

  // mining bypasses the particle factory, so single chips are scaled for fractional amounts to work on one block
  @WrapOperation(method = "addBlockDestroyEffects",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/EffectRenderer;addEffect(Lnet/minecraft/client/particle/EntityFX;)V"))
  private void sui$debris(EffectRenderer renderer, EntityFX fx, Operation<Void> original,
      @Local(argsOnly = true) Block block, @Local(argsOnly = true, ordinal = 3) int metadata) {
    int count = ParticleMultiplierModule.count("blockcrack");
    if (count > 0) original.call(renderer, fx);
    for (int i = 1; i < count; i++) {
      double x = fx.posX, y = fx.posY, z = fx.posZ;
      double vx = x - Math.floor(x) - 0.5, vy = y - Math.floor(y) - 0.5, vz = z - Math.floor(z) - 0.5;
      EntityFX extra = new EntityDiggingFX(fx.worldObj, x, y, z, vx, vy, vz, block, metadata)
          .applyColourMultiplier((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
      original.call(renderer, extra);
    }
  }
}
