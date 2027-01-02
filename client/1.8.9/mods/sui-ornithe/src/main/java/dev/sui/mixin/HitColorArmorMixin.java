package dev.sui.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.hurttint.LegacyHitColor;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives armor the hit color of its wearer.
 */
@Mixin(LayerArmorBase.class)
public abstract class HitColorArmorMixin {
  @Inject(method = "renderLayer", at = @At("TAIL"), require = 0)
  private void sui$hitColor(EntityLivingBase entity, float swing, float swingAmount, float partialTicks, float age, float yaw, float pitch,
      float scale, int slot, CallbackInfo ci, @Local ModelBase model) {
    LegacyHitColor.draw(model, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
  }
}
