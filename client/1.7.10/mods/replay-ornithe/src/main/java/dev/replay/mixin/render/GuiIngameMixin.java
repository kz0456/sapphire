package dev.replay.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.render.Scene;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.scoreboard.ScoreObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides the parts of the HUD that the picture leaves out.
 *
 * <p>This version draws most of them in one method.
 */
@Mixin(value = GuiIngame.class, priority = 2000)
public abstract class GuiIngameMixin {
  /**
   * Hides the hotbar and the experience and jump bars.
   *
   * <p>The hotbar and slot marker start at 0,0 and 0,22 of the texture, and the bars are its rows 64 to 89.
   */
  @WrapOperation(method = "renderGameOverlay(FZII)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;drawTexturedModalRect(IIIIII)V"))
  private void replay$icon(GuiIngame gui, int x, int y, int u, int v, int width, int height, Operation<Void> original) {
    if (Scene.view != null && u == 0) {
      boolean crosshair = v == 0 && width == 16;
      boolean hotbar = width == 182 && v == 0 || width == 24 && v == 22 || v >= 64 && v <= 89;
      if (crosshair && !Scene.view.crosshair || hotbar && !Scene.view.hotbar) return;
    }
    original.call(gui, x, y, u, v, width, height);
  }

  @WrapMethod(method = "renderInventorySlot")
  private void replay$slot(int slot, int x, int y, float partialTicks, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hotbar) original.call(slot, x, y, partialTicks);
  }

  @WrapMethod(method = "renderIcons")
  private void replay$bars(int width, int height, Operation<Void> original) {
    if (Scene.view == null || Scene.view.hotbar) original.call(width, height);
  }

  @ModifyExpressionValue(method = "renderGameOverlay(FZII)V",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/entity/EntityClientPlayerMP;experienceLevel:I"))
  private int replay$level(int level) {
    return Scene.view == null || Scene.view.hotbar ? level : 0;
  }

  @ModifyExpressionValue(method = "renderGameOverlay(FZII)V",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiIngame;remainingHighlightTicks:I"))
  private int replay$itemName(int ticks) {
    return Scene.view == null || Scene.view.hotbar ? ticks : 0;
  }

  @WrapMethod(method = "renderBossHealth")
  private void replay$bossBar(Operation<Void> original) {
    if (Scene.view == null || Scene.view.bossBar) original.call();
  }

  @WrapMethod(method = "renderScoreboard")
  private void replay$scoreboard(ScoreObjective objective, int height, int width, FontRenderer font,
      Operation<Void> original) {
    if (Scene.view == null || Scene.view.scoreboard) original.call(objective, height, width, font);
  }

  @ModifyExpressionValue(method = "renderGameOverlay(FZII)V",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiIngame;recordPlayingUpFor:I"))
  private int replay$actionBar(int ticks) {
    return Scene.view == null || Scene.view.actionBar ? ticks : 0;
  }
}
