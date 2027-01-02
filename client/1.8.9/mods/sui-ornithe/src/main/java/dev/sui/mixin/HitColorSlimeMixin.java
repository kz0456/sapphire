package dev.sui.mixin;

import dev.sui.feature.hurttint.LegacyHitColor;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.layers.LayerSlimeGel;
import net.minecraft.entity.monster.EntitySlime;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives the outside of a slime the hit color.
 */
@Mixin(LayerSlimeGel.class)
public abstract class HitColorSlimeMixin {
  @Shadow @Final private ModelBase slimeModel;

  @Inject(method = "doRenderLayer(Lnet/minecraft/entity/monster/EntitySlime;FFFFFFF)V", at = @At("TAIL"), require = 0)
  private void sui$hitColor(EntitySlime entity, float swing, float swingAmount, float partialTicks, float age, float yaw, float pitch,
      float scale, CallbackInfo ci) {
    LegacyHitColor.draw(slimeModel, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
  }
}
