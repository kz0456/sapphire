package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.feature.Features;
import dev.sui.feature.betterhurtcam.BetterHurtCamModule;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EntityRenderer.class)
public abstract class BetterHurtCamEntityRendererMixin {
  @ModifyExpressionValue(method = "hurtCameraEffect", at = @At(value = "FIELD",
      target = "Lnet/minecraft/entity/EntityLivingBase;attackedAtYaw:F"), require = 1)
  private float sui$hurtYaw(float yaw) {
    BetterHurtCamModule module = Features.get(BetterHurtCamModule.class);
    return module != null && module.enabled() && (module.oldTypeIn18.get() || "OLD".equals(module.type.get())) ? 0F : yaw;
  }

  // the death roll, incoming yaw, damage roll and outgoing yaw share the same strength
  @ModifyArg(method = "hurtCameraEffect", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V"), index = 0, require = 4)
  private float sui$hurtAngle(float angle) {
    BetterHurtCamModule module = Features.get(BetterHurtCamModule.class);
    if (module == null || !module.enabled()) return angle;
    return angle * (module.enableHurtCam.get() ? module.multiplier.get() : 0F);
  }
}
