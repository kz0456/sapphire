package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hides the hand.
 *
 * <p>The fire and water in front of the eyes stay.
 */
@Mixin(value = ItemRenderer.class, priority = 2000)
public abstract class ItemRendererMixin {
  @WrapMethod(method = "renderItemInFirstPerson")
  private void replay$hand(float partialTicks, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hand) original.call(partialTicks);
  }
}
