package dev.sui.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.oldanimations.OldAnimationsHooks;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Keeps the first-person hand swinging while an item is in use, for block hitting.
 */
@Mixin(ItemRenderer.class)
public abstract class OldAnimationsItemRendererMixin {
  @ModifyArg(method = "renderItemInFirstPerson",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;transformFirstPersonItem(FF)V"), index = 1, require = 0)
  private float sui$oldBlockHitSwing(float swing, @Local(argsOnly = true) float partialTicks) {
    try { return OldAnimationsHooks.firstPersonSwing(swing, partialTicks); } catch (Throwable ignored) { return swing; }
  }
}
