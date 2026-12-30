package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides arrows stuck in players and mobs.
 */
@Mixin(RendererLivingEntity.class)
public abstract class HideStuckArrowsMixin {
  @Inject(method = "renderArrowsStuckInEntity", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hideStuckArrows(EntityLivingBase entity, float partialTicks, CallbackInfo ci) {
    if (GlobalOptions.hideStuckArrows) ci.cancel();
  }
}
