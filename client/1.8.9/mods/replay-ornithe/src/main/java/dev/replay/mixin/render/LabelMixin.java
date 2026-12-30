package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.render.Scene;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hides the labels that are not above living things.
 */
@Mixin(value = Render.class, priority = 2000)
public abstract class LabelMixin {
  @WrapMethod(method = "renderLivingLabel")
  private void replay$label(Entity entity, String text, double x, double y, double z, int distance,
      Operation<Void> original) {
    if (Scene.view == null || Scene.view.nameTags) original.call(entity, text, x, y, z, distance);
  }
}
