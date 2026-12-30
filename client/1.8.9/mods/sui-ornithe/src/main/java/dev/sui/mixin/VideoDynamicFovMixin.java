package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.render.DynamicFov;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Applies "Dynamic FOV" to the FOV target of the tick, which both renderers draw with.
 */
@Mixin(EntityRenderer.class)
public abstract class VideoDynamicFovMixin {
  @ModifyExpressionValue(method = "updateFovModifierHand",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;getFovModifier()F"), require = 0)
  private float sui$dynamicFov(float multiplier) {
    return DynamicFov.target(multiplier);
  }
}
