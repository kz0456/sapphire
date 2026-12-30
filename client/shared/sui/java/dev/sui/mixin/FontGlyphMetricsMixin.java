package dev.sui.mixin;

import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.FontRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FontRenderer.class, priority = 950)
public abstract class FontGlyphMetricsMixin {
  @Shadow private void readGlyphSizes() { throw new AssertionError(); }

  @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
  private void sui$reloadGlyphSizes(CallbackInfo ci) {
    readGlyphSizes();
  }

  /**
   * Returns the left edge of a glyph.
   *
   * <p>A packed left edge of 8 or more is sign-extended when Java promotes the byte to an int.
   */
  @Expression("? >>> 4")
  @ModifyExpressionValue(method = {"renderUnicodeChar", "getCharWidth"}, at = @At("MIXINEXTRAS:EXPRESSION"))
  private int sui$glyphLeft(int left) {
    return left & 15;
  }

  /**
   * Returns the full advance of a glyph.
   *
   * <p>The quad subtracts one unit for spacing, but HD sheets can have ink in it.
   */
  @Expression("? - 0.01")
  @ModifyExpressionValue(method = "renderDefaultChar", at = @At("MIXINEXTRAS:EXPRESSION"))
  private float sui$drawFullAdvance(float right) {
    return Math.min(right + 1.0F, 8.99F);
  }

  /**
   * Makes a color code clear bold when text is measured, as it does when it is drawn.
   *
   * <p>The width loop of vanilla only recognizes an explicit reset.
   */
  @ModifyVariable(method = "getStringWidth", at = @At("HEAD"), argsOnly = true)
  private String sui$measureColourReset(String text) {
    if (text == null) return null;
    boolean bold = false;
    StringBuilder measured = null;
    for (int i = text.indexOf('\u00a7'); i >= 0 && i + 1 < text.length(); i = text.indexOf('\u00a7', i + 2)) {
      char code = Character.toLowerCase(text.charAt(i + 1));
      if (code == 'l') bold = true;
      else if (code == 'r') bold = false;
      else if (bold && ((code >= '0' && code <= '9') || (code >= 'a' && code <= 'f'))) {
        if (measured == null) measured = new StringBuilder(text);
        measured.setCharAt(i + 1, 'r');
        bold = false;
      }
    }
    return measured == null ? text : measured.toString();
  }
}
