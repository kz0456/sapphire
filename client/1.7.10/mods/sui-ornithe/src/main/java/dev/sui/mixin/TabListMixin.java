package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.tablist.TabListModule;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.scoreboard.ScoreObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

/**
 * Applies the tab list options.
 *
 * <p>1.7.10 draws the tab list at the end of the in-game overlay. Each hook only hands a value to the
 * {@link TabListModule}, which leaves every box that is not the list's own unchanged.
 */
@Mixin(GuiIngame.class)
public abstract class TabListMixin {
  /**
   * The first text after the player limit is read, which is a row's name.
   */
  @WrapOperation(method = "renderGameOverlay",
      slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/network/NetHandlerPlayClient;currentServerMaxPlayers:I")),
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;III)I", ordinal = 0))
  private int sui$drawName(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original,
      @Local GuiPlayerInfo player, @Local(index = 18) int width, @Local(index = 12) ScoreObjective objective) {
    return TabListModule.drawName(font, text, x, y, color, original, player, width, objective);
  }

  @WrapOperation(method = "renderGameOverlay",
      slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/network/NetHandlerPlayClient;currentServerMaxPlayers:I")),
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;III)I", ordinal = 1))
  private int sui$drawScore(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original) {
    return TabListModule.drawScore(font, text, x, y, color, original);
  }

  @ModifyArg(
      method = "renderGameOverlay",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;drawRect(IIIII)V"),
      index = 4,
      require = 0)
  private int sui$box(int left, int top, int right, int bottom, int color) {
    return TabListModule.box(color);
  }

  /**
   * The only icon drawn after the list reads a player's ping, which is their ping bars.
   */
  @ModifyArg(
      method = "renderGameOverlay",
      slice = @Slice(from = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiPlayerInfo;responseTime:I")),
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiIngame;drawTexturedModalRect(IIIIII)V"),
      index = 4,
      require = 0)
  private int sui$ping(int x, int y, int u, int v, int width, int height) {
    return TabListModule.ping(x, y, width);
  }
}
