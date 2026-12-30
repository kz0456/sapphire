package dev.sui.font;

import dev.sapphire.text.T;
import dev.sui.Sui;
import java.awt.Font;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/**
 * Provides the faces behind Geist, for letters it does not have.
 *
 * <p>The first is drawn for the language in use, since Japanese and Chinese share character codes but not shapes. The
 * computer's own faces follow, for names in another script.
 */
final class Faces {
  private Faces() {}

  private static final Map<String, Font> LOADED = new HashMap<>();
  private static Font system;

  /**
   * Returns the first face that has a character, or null when the game's font should draw it.
   */
  static Font find(char c, Font main, boolean bold, float pixels) {
    if (!letter(c)) return null;
    if (main.canDisplay(c)) return main;
    if (T.dense()) {
      Font own = language(T.language() + (bold ? "-b" : "-r"));
      if (own != null && own.canDisplay(c)) return own.deriveFont(pixels);
    }
    if (system == null) system = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
    return system.canDisplay(c) ? system.deriveFont(bold ? Font.BOLD : Font.PLAIN, pixels) : null;
  }

  /**
   * Whether this is a character of a script that needs no joining, or punctuation that goes with one. Symbols are left
   * to the game's font.
   */
  private static boolean letter(char c) {
    if (c < 0x0530 || c >= 0x1E00 && c < 0x2000) return Character.isLetter(c);
    return c >= 0x2010 && c <= 0x2027 || c == '\u202f' || c >= 0x2190 && c <= 0x2193 || c == '\u21b5' || c >= 0x2E80 && c <= 0x9FFF || c >= 0xAC00 && c <= 0xD7A3
        || c >= 0xF900 && c <= 0xFAFF || c >= 0xFF00 && c <= 0xFFEF;
  }

  private static Font language(String name) {
    if (LOADED.containsKey(name)) return LOADED.get(name);
    Font font = null;
    try (InputStream in = Minecraft.getMinecraft().getResourceManager()
        .getResource(new ResourceLocation("sapphire", "ui/font/" + name + ".ttf")).getInputStream()) {
      font = Font.createFont(Font.TRUETYPE_FONT, in);
    } catch (Exception missing) {
      Sui.reportOnce("font " + name, missing);
    }
    LOADED.put(name, font);
    return font;
  }
}
