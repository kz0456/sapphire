package dev.sui.mixin;

import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a crouching player's cape on their back, with the offsets of later Minecraft versions.
 *
 * <p>1.8 lowers the crouched body by 3.2 pixels but the cape only by 2.
 */
@Mixin(ModelPlayer.class)
public abstract class CapeSneakMixin {
  @Shadow private ModelRenderer bipedCape;

  @Inject(method = "setRotationAngles(FFFFFFLnet/minecraft/entity/Entity;)V", at = @At("TAIL"), require = 0)
  private void sui$capeOnBack(float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch,
      float scale, Entity entity, CallbackInfo ci) {
    boolean crouched = entity != null && entity.isSneaking();
    bipedCape.rotationPointY = crouched ? 1.85F : 0.0F;
    bipedCape.rotationPointZ = crouched ? 1.4F : 0.0F;
  }
}
