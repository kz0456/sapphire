package dev.sui.mixin;

import dev.sui.feature.labels.LabelQueue;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the labels after the rest of the world, before the game clears the world's depth for the hand.
 *
 * <p>The priority is above the default, so that borders and holograms of the server are drawn first.
 */
@Mixin(value = EntityRenderer.class, priority = 1100)
public abstract class LabelsEntityRendererMixin {
  @Inject(method = "renderWorld(FJ)V", at = @At(value = "INVOKE_STRING",
      target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V", args = "ldc=hand", shift = At.Shift.AFTER), require = 1)
  private void sui$drawLabels(CallbackInfo ci) {
    LabelQueue.draw();
  }
}
