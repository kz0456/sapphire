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
    return module != null && module.enabled() && "OLD".equals(module.type.get()) ? 0F : yaw;
  }

  // with HitFix the hit lands earlier, but the tilt still starts where 1.7.10 starts it (see HurtClock)
  @ModifyExpressionValue(method = "hurtCameraEffect", at = @At(value = "FIELD",
      target = "Lnet/minecraft/entity/EntityLivingBase;hurtTime:I"), require = 1)
  private int sui$hurtTimer(int hurtTime) {
    return dev.sui.feature.hitfix.HitFixModule.tiltTimer(net.minecraft.client.Minecraft.getMinecraft().renderViewEntity, hurtTime);
  }

  // the death roll, incoming yaw, damage roll and outgoing yaw share the same strength
  @ModifyArg(method = "hurtCameraEffect", at = @At(value = "INVOKE",
      target = "Lorg/lwjgl/opengl/GL11;glRotatef(FFFF)V", remap = false), index = 0, require = 4)
  private float sui$hurtAngle(float angle) {
    BetterHurtCamModule module = Features.get(BetterHurtCamModule.class);
    if (module == null || !module.enabled()) return angle;
    return angle * (module.enableHurtCam.get() ? module.multiplier.get() : 0F);
  }
}
