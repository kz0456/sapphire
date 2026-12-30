package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.viewangle.ViewAngleModule;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Changes only the underwater step of the FOV for FOV Changer. The return value is left for Zoom.
 */
@Mixin(EntityRenderer.class)
public abstract class ViewAngleEntityRendererMixin {
  @ModifyConstant(method = "getFOVModifier", constant = @Constant(floatValue = 60.0F), require = 0)
  private float sui$viewAngleWater(float vanilla) {
    ViewAngleModule module = ViewAngleModule.active();
    if (module == null) return vanilla;
    try {
      return module.waterNumerator(vanilla);
    } catch (Throwable error) {
      Sui.reportOnce("FOV changer water", error);
      return vanilla;
    }
  }
}
