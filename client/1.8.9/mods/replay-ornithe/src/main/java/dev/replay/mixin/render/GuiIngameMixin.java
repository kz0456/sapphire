package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.render.Scene;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.scoreboard.ScoreObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides the parts of the HUD that the picture leaves out.
 */
@Mixin(value = GuiIngame.class, priority = 2000)
public abstract class GuiIngameMixin {
  @WrapMethod(method = "renderTooltip")
  private void replay$hotbar(ScaledResolution size, float partialTicks, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hotbar) original.call(size, partialTicks);
  }

  @WrapMethod(method = {"renderPlayerStats", "renderSelectedItem"})
  private void replay$bars(ScaledResolution size, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hotbar) original.call(size);
  }

  @WrapMethod(method = {"renderExpBar", "renderHorseJumpBar"})
  private void replay$experience(ScaledResolution size, int x, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hotbar) original.call(size, x);
  }

  @WrapOperation(method = "renderGameOverlay",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;showCrosshair()Z"))
  private boolean replay$crosshair(GuiIngame gui, Operation<Boolean> original) {
    return (Scene.view == null || Scene.view.crosshair) && original.call(gui);
  }

  @WrapMethod(method = "renderBossHealth")
  private void replay$bossBar(Operation<Void> original) {
    if (Scene.view == null || Scene.view.bossBar) original.call();
  }

  @WrapMethod(method = "renderScoreboard")
  private void replay$scoreboard(ScoreObjective objective, ScaledResolution size, Operation<Void> original) {
    if (Scene.view == null || Scene.view.scoreboard) original.call(objective, size);
  }

  @ModifyExpressionValue(method = "renderGameOverlay",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiIngame;recordPlayingUpFor:I"))
  private int replay$actionBar(int ticks) {
    return Scene.view == null || Scene.view.actionBar ? ticks : 0;
  }

  @ModifyExpressionValue(method = "renderGameOverlay",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiIngame;titlesTimer:I"))
  private int replay$title(int ticks) {
    return Scene.view == null || Scene.view.titles ? ticks : 0;
  }
}
