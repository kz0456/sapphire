package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the extra layers of distant players and mobs (armor, held items, capes, hats) for the "Entity detail distance"
 * setting.
 */
@Mixin(RendererLivingEntity.class)
public abstract class LivingLayersDistanceMixin {
  @Inject(method = "renderLayers", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$farLayers(EntityLivingBase entity, float a, float b, float c, float d, float e, float f, float g, CallbackInfo ci) {
    int blocks = GlobalOptions.layerDistance;
    if (blocks <= 0 || blocks >= 128) return;
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.thePlayer == null || entity == mc.thePlayer || entity == mc.getRenderViewEntity()) return;
    if (entity.getDistanceSqToEntity(mc.thePlayer) > (double) blocks * blocks) ci.cancel();
  }
}
