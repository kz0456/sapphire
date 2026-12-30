package dev.replay.v;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

/**
 * Returns the text fields of a screen, class by class from its own up, in declared order.
 *
 * <p>Must be called on the client thread.
 */
final class TextFields {
  private static final Map<Class<?>, Field[]> KNOWN = new HashMap<>();

  private TextFields() {}

  static List<GuiTextField> of(GuiScreen screen) {
    List<GuiTextField> found = new ArrayList<>();
    for (Field field : KNOWN.computeIfAbsent(screen.getClass(), TextFields::fields)) {
      try {
        GuiTextField value = (GuiTextField) field.get(screen);
        if (value != null) found.add(value);
      } catch (IllegalAccessException e) {
        // left out
      }
    }
    return found;
  }

  private static Field[] fields(Class<?> screen) {
    List<Field> found = new ArrayList<>();
    for (Class<?> type = screen; type != null && type != GuiScreen.class; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (!GuiTextField.class.isAssignableFrom(field.getType())) continue;
        field.setAccessible(true);
        found.add(field);
      }
    }
    return found.toArray(new Field[0]);
  }
}
