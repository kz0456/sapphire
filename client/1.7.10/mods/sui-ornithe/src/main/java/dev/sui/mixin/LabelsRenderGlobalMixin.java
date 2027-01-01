package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sui.feature.labels.LabelQueue;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Holds the labels back while the world's entities are drawn.
 */
@Mixin(RenderGlobal.class)
public abstract class LabelsRenderGlobalMixin {
  @WrapMethod(method = "renderEntities")
  private void sui$holdLabels(EntityLivingBase viewer, ICamera camera, float partialTicks, Operation<Void> original) {
    LabelQueue.begin(partialTicks);
    try {
      original.call(viewer, camera, partialTicks);
    } finally {
      LabelQueue.end();
    }
  }
}
