package dev.sui.mixin;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets Nametags draw the label of a sneaking entity through vanilla's label routine.
 */
@Mixin(Render.class)
public interface LabelsRenderInvoker {
  @Invoker("renderLivingLabel")
  void sui$drawLivingLabel(Entity owner, String text, double x, double y, double z, int maxDistance);
}
