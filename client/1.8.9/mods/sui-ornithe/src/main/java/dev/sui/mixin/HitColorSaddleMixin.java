package dev.sui.mixin;

import dev.sui.feature.hurttint.LegacyHitColor;
import net.minecraft.client.model.ModelPig;
import net.minecraft.client.renderer.entity.layers.LayerSaddle;
import net.minecraft.entity.passive.EntityPig;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives the saddle of a pig the hit color.
 */
@Mixin(LayerSaddle.class)
public abstract class HitColorSaddleMixin {
  @Shadow @Final private ModelPig pigModel;

  @Inject(method = "doRenderLayer(Lnet/minecraft/entity/passive/EntityPig;FFFFFFF)V", at = @At("TAIL"), require = 0)
  private void sui$hitColor(EntityPig entity, float swing, float swingAmount, float partialTicks, float age, float yaw, float pitch,
      float scale, CallbackInfo ci) {
    LegacyHitColor.draw(pigModel, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
  }
}
