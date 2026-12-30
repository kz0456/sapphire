package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.sui.feature.tablist.TabListModule;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Slice;

/**
 * Applies the tab list options.
 *
 * <p>Each hook only hands a value to the {@link TabListModule}, which decides.
 */
@Mixin(GuiPlayerTabOverlay.class)
public abstract class TabListMixin {
  /**
   * The start of the list, where the players are sorted once per frame.
   */
  @ModifyArg(
      method = "renderPlayerlist",
      at = @At(value = "INVOKE", target = "Lcom/google/common/collect/Ordering;sortedCopy(Ljava/lang/Iterable;)Ljava/util/List;"),
      index = 0,
      require = 0)
  private Iterable<?> sui$begin(Iterable<?> players) {
    TabListModule.begin();
    return players;
  }

  /**
   * Notes which player each row will be.
   *
   * <p>The first loop measures every name in row order.
   */
  @ModifyArg(
      method = "renderPlayerlist",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;getPlayerName(Lnet/minecraft/client/network/NetworkPlayerInfo;)Ljava/lang/String;", ordinal = 0),
      index = 0,
      require = 0)
  private NetworkPlayerInfo sui$record(NetworkPlayerInfo info) {
    TabListModule.record(info);
    return info;
  }

  @ModifyExpressionValue(method = "renderPlayerlist",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;getStringWidth(Ljava/lang/String;)I", ordinal = 0))
  private int sui$nameWidth(int width) {
    return TabListModule.nameWidth(width);
  }

  /**
   * Limits the width used for scores.
   *
   * <p>Vanilla limits the whole grid but still places scores with the unlimited name width.
   */
  @WrapOperation(method = "renderPlayerlist",
      at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 1))
  private int sui$fitColumns(int requested, int limit, Operation<Integer> original,
      @Local(index = 10) int columns, @Local(index = 6) LocalIntRef name, @Local(index = 12) LocalIntRef score) {
    int width = original.call(requested, limit);
    TabListModule.fitColumns((requested - width + columns - 1) / columns, name, score);
    return width;
  }

  /**
   * Draws both normal and spectator names, but not the header and footer.
   */
  @WrapOperation(method = "renderPlayerlist",
      slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;getPlayerName(Lnet/minecraft/client/network/NetworkPlayerInfo;)Ljava/lang/String;", ordinal = 1),
          to = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;drawPing(IIILnet/minecraft/client/network/NetworkPlayerInfo;)V")),
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;FFI)I"),
      require = 2)
  private int sui$drawName(FontRenderer font, String text, float x, float y, int color, Operation<Integer> original) {
    return TabListModule.drawName(font, text, x, y, color, original);
  }

  /**
   * Keeps both score formats inside their space.
   *
   * <p>Narrow columns use a number for hearts too.
   */
  @WrapOperation(method = "drawScoreboardValues",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;FFI)I"),
      require = 2)
  private int sui$drawScore(FontRenderer font, String text, float x, float y, int color, Operation<Integer> original,
      @Local(argsOnly = true, index = 4) int left, @Local(argsOnly = true, index = 5) int right) {
    return TabListModule.drawScore(font, text, x, y, color, original, left, right);
  }

  /**
   * The width of the ping bars and their gap in each column.
   */
  @ModifyConstant(method = "renderPlayerlist", constant = @Constant(intValue = 13), require = 0)
  private int sui$pingColumn(int width) {
    return TabListModule.pingColumn(width);
  }

  @ModifyArg(
      method = "renderPlayerlist",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;drawRect(IIIII)V"),
      index = 4,
      require = 0)
  private int sui$box(int left, int top, int right, int bottom, int color) {
    return TabListModule.box(color);
  }

  @ModifyArg(
      method = "drawPing",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiPlayerTabOverlay;drawTexturedModalRect(IIIIII)V"),
      index = 4,
      require = 0)
  private int sui$ping(int x, int y, int u, int v, int width, int height) {
    return TabListModule.ping(x, y, width);
  }
}
