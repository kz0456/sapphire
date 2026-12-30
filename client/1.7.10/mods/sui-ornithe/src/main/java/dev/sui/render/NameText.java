package dev.sui.render;

import dev.sui.mixin.ChatComponentStyleAccessor;
import java.util.HashMap;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * Remembers the formatted text of name tags.
 *
 * <p>Vanilla builds the entity's name as a new component every frame and formats it through a deep copy. A plain text
 * component with no siblings and no formatting always becomes its text followed by a reset code, so that string is kept
 * per name. Anything else is formatted by the game.
 */
public final class NameText {
  private static final HashMap<String, String> FORMATTED = new HashMap<>();

  private NameText() {}

  public static String formatted(IChatComponent component) {
    if (component != null && component.getClass() == ChatComponentText.class && component.getSiblings().isEmpty()
        && unformatted(component)) {
      String text = ((ChatComponentText) component).getChatComponentText_TextValue();
      String out = FORMATTED.get(text);
      if (out == null) {
        if (FORMATTED.size() >= 1024) FORMATTED.clear();
        out = text + EnumChatFormatting.RESET;
        FORMATTED.put(text, out);
      }
      return out;
    }
    return component.getFormattedText();
  }

  private static boolean unformatted(IChatComponent component) {
    // the vanilla getter creates a ChatStyle and walks the siblings even on a new plain label
    ChatStyle style = component instanceof ChatComponentStyleAccessor
        ? ((ChatComponentStyleAccessor) component).sui$existingStyle() : component.getChatStyle();
    return style == null || style.getFormattingCode().isEmpty();
  }
}
