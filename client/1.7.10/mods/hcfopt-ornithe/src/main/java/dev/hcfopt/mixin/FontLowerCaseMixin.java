package dev.hcfopt.mixin;

import java.util.Locale;
import net.minecraft.client.gui.FontRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Skips the lowercased copy of text that does not need one.
 *
 * <p>Vanilla only reads the character after a section sign from it, so ASCII text with lowercase codes can use the
 * original string. The last result is kept for the other codes in the same line and its shadow.
 */
@Mixin(FontRenderer.class)
public abstract class FontLowerCaseMixin {
  @Unique private String hcfopt$lastText;
  @Unique private String hcfopt$lastLower;
  @Unique private Locale hcfopt$lastLocale;

  @Redirect(
      method = "renderStringAtPos",
      at = @At(value = "INVOKE", target = "Ljava/lang/String;toLowerCase()Ljava/lang/String;"),
      require = 0)
  private String hcfopt$lowerOnce(String text) {
    Locale locale = Locale.getDefault();
    if (text != hcfopt$lastText || locale != hcfopt$lastLocale) {
      hcfopt$lastLower = hcfopt$codeSource(text, locale);
      hcfopt$lastText = text;
      hcfopt$lastLocale = locale;
    }
    return hcfopt$lastLower;
  }

  @Unique private static String hcfopt$codeSource(String text, Locale locale) {
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\u00a7' && i + 1 < text.length()) {
        c = text.charAt(++i);
        if (c >= 'A' && c <= 'Z') return text.toLowerCase(locale);
      }
      // lowercasing Unicode can change the number of characters before the code
      if (c > 127) return text.toLowerCase(locale);
    }
    return text;
  }
}
