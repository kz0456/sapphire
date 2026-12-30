package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.crosshair.CrosshairModule;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws Sapphire's crosshair where the game asks whether to show its own, which is then skipped.
 */
@Mixin(GuiIngame.class)
public abstract class CrosshairGuiIngameMixin {
  @WrapOperation(method = "renderGameOverlay",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;showCrosshair()Z"),
      require = 0)
  private boolean sui$crosshair(GuiIngame self, Operation<Boolean> original, @Local(argsOnly = true) float partialTicks) {
    boolean vanilla = original.call(self);
    return !CrosshairModule.takeOver(vanilla, partialTicks) && vanilla;
  }
}
