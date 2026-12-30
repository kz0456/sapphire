package dev.replay.v;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

/**
 * Lays out a replayed screen for the size of the picture.
 *
 * <p>Screens build new text fields when this happens, so the text is carried over.
 */
final class ScreenLayout {
  private ScreenLayout() {}

  static void apply(GuiScreen screen, Minecraft mc, int width, int height) {
    Map<Field, GuiTextField> before = fields(screen);
    screen.setWorldAndResolution(mc, width, height);
    Map<Field, GuiTextField> after = fields(screen);
    for (Map.Entry<Field, GuiTextField> entry : before.entrySet()) {
      GuiTextField field = after.get(entry.getKey());
      if (field == null || field == entry.getValue()) continue;
      field.setText(entry.getValue().getText());
      field.setCursorPosition(entry.getValue().getCursorPosition());
    }
  }

  private static Map<Field, GuiTextField> fields(GuiScreen screen) {
    Map<Field, GuiTextField> found = new LinkedHashMap<>();
    for (Class<?> type = screen.getClass(); type != null && type != GuiScreen.class; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (!GuiTextField.class.isAssignableFrom(field.getType())) continue;
        try {
          field.setAccessible(true);
          GuiTextField value = (GuiTextField) field.get(screen);
          if (value != null) found.put(field, value);
        } catch (IllegalAccessException | RuntimeException e) {
          // the text is lost, but the screen still draws
        }
      }
    }
    return found;
  }
}
