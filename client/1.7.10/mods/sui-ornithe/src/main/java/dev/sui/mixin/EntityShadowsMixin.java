package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import dev.sui.config.LegacyPlayerHeight;
import dev.sui.hud.InventoryModel;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hides the round shadow under entities with "Entity shadows" off.
 */
@Mixin(Render.class)
public abstract class EntityShadowsMixin {
  @Redirect(method = "renderShadow", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getShadowSize()F"), require = 3)
  private float sui$shadowHeight(Entity entity, Entity rendered, double x, double y, double z, float alpha, float partial) {
    if (!(entity instanceof EntityPlayerSP)) return entity.getShadowSize();
    // the local player stores its Y at the eyes, so floor() has to stay on the supporting block at whole heights
    return -entity.yOffset + LegacyPlayerHeight.bob(entity, partial) + 0.00001f;
  }

  @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true, require = 1)
  private void sui$noShadow(Entity entity, double x, double y, double z, float shadowAlpha, float partialTicks, CallbackInfo ci) {
    if (!GlobalOptions.entityShadows || InventoryModel.drawing()) ci.cancel();
  }
}
