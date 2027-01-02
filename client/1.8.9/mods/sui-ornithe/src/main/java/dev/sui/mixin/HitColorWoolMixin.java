package dev.sui.mixin;

import dev.sui.feature.hurttint.LegacyHitColor;
import net.minecraft.client.model.ModelSheep1;
import net.minecraft.client.renderer.entity.layers.LayerSheepWool;
import net.minecraft.entity.passive.EntitySheep;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives the wool of a sheep the hit color.
 */
@Mixin(LayerSheepWool.class)
public abstract class HitColorWoolMixin {
  @Shadow @Final private ModelSheep1 sheepModel;

  @Inject(method = "doRenderLayer(Lnet/minecraft/entity/passive/EntitySheep;FFFFFFF)V", at = @At("TAIL"), require = 0)
  private void sui$hitColor(EntitySheep entity, float swing, float swingAmount, float partialTicks, float age, float yaw, float pitch,
      float scale, CallbackInfo ci) {
    LegacyHitColor.draw(sheepModel, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
  }
}
