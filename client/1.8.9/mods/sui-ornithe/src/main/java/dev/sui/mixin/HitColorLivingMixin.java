package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.feature.hurttint.LegacyHitColor;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Replaces the hit color of 1.8 with the one of 1.7.
 */
@Mixin(RendererLivingEntity.class)
public abstract class HitColorLivingMixin {
  @Shadow protected ModelBase mainModel;

  @ModifyExpressionValue(method = "setBrightness", require = 0, at = {
      @At(value = "FIELD", target = "Lnet/minecraft/entity/EntityLivingBase;hurtTime:I", opcode = Opcodes.GETFIELD),
      @At(value = "FIELD", target = "Lnet/minecraft/entity/EntityLivingBase;deathTime:I", opcode = Opcodes.GETFIELD)})
  private int sui$noOverlay(int time) {
    return time > 0 && LegacyHitColor.active() ? 0 : time;
  }

  // the body comes after the layers, as some of them draw over it at the same depth
  @WrapOperation(method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V", require = 0,
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RendererLivingEntity;renderLayers(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V"))
  private void sui$hitColor(RendererLivingEntity<?> renderer, EntityLivingBase entity, float swing, float swingAmount, float partialTicks,
      float age, float yaw, float pitch, float scale, Operation<Void> original) {
    original.call(renderer, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
    LegacyHitColor.draw(mainModel, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
  }
}
