package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.viewoverlays.ViewOverlaysModule;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws the first-person arm see-through while invisible.
 *
 * <p>Vanilla sets an opaque color at the start of these methods, so the fade goes around the model call and is undone in a
 * finally block.
 */
@Mixin(RenderPlayer.class)
public abstract class ViewOverlaysRenderPlayerMixin {
  @WrapOperation(method = "renderRightArm",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelPlayer;renderRightArm()V"),
      require = 0)
  private void sui$fadeRightArm(ModelPlayer model, Operation<Void> original) {
    ViewOverlaysModule module = sui$startFade();
    try {
      original.call(model);
    } finally {
      sui$endFade(module);
    }
  }

  @WrapOperation(method = "renderLeftArm",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelPlayer;renderLeftArm()V"),
      require = 0)
  private void sui$fadeLeftArm(ModelPlayer model, Operation<Void> original) {
    ViewOverlaysModule module = sui$startFade();
    try {
      original.call(model);
    } finally {
      sui$endFade(module);
    }
  }

  private static ViewOverlaysModule sui$startFade() {
    try {
      ViewOverlaysModule module = ViewOverlaysModule.active();
      if (module != null) module.armFadeOn();
      return module;
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks arm fade", error);
      return null;
    }
  }

  private static void sui$endFade(ViewOverlaysModule module) {
    if (module == null) return;
    try {
      module.armFadeOff();
    } catch (Throwable error) {
      Sui.reportOnce("Overlay Tweaks arm fade", error);
    }
  }
}
