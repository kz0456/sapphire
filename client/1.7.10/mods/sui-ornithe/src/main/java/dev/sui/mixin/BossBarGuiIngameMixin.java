package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.hud.module.BossBarModule;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides the game's own boss bar, which the Boss bar module draws at its place on the HUD.
 */
@Mixin(GuiIngame.class)
public abstract class BossBarGuiIngameMixin {
  @WrapOperation(
      method = "renderGameOverlay(FZII)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;renderBossHealth()V"),
      require = 0)
  private void sui$bossBarToHud(GuiIngame gui, Operation<Void> original) {
    boolean moved;
    try {
      moved = BossBarModule.takesOver();
    } catch (Throwable error) {
      moved = false;
    }
    if (!moved) original.call(gui);
  }
}
