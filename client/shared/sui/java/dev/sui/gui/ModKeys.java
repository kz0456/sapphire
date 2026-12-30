package dev.sui.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;

/**
 * Adds the keybinds that mods register with Minecraft to the mods menu.
 *
 * <p>These are otherwise only reachable in Options > Controls. They are shown on one "Keybinds" card, with a heading per
 * key category.
 */
final class ModKeys {
  private ModKeys() {}

  /**
   * Returns the "Keybinds" card, or null when no mod registered a key of its own.
   */
  static ConfigSnapshot.Mod card() {
    Map<String, List<ConfigSnapshot.Row>> byCategory = new LinkedHashMap<>();
    KeyBinding[] all = Minecraft.getMinecraft().gameSettings.keyBindings;
    for (KeyBinding binding : all) {
      String category = binding.getKeyCategory();
      if (category == null || category.startsWith("key.categories")) continue;
      String id = readable(category);
      // already on the Waypoints and Clips cards.
      if (id.equalsIgnoreCase("Envoy") || id.equals("Clips")) continue;
      List<ConfigSnapshot.Row> rows = byCategory.get(id);
      if (rows == null) {
        rows = new ArrayList<>();
        byCategory.put(id, rows);
      }
      rows.add(row(binding));
    }
    // use one card with a heading per category. a card per category used to be created, named after the mod, but
    // "Motion Blur" next to "Motion Blur keys" looked like the same mod twice.
    List<ConfigSnapshot.Section> sections = new ArrayList<>();
    for (Map.Entry<String, List<ConfigSnapshot.Row>> entry : byCategory.entrySet())
      sections.add(new ConfigSnapshot.Section(entry.getKey(), entry.getValue()));
    return sections.isEmpty() ? null : new ConfigSnapshot.Mod("keys:all", "Keybinds", "Mods", sections);
  }

  private static ConfigSnapshot.Row row(final KeyBinding binding) {
    ConfigSnapshot.Accessor accessor = new ConfigSnapshot.Accessor() {
      public Object get() {
        return binding.getKeyCode();
      }

      public boolean set(Object value) {
        int key = ((Number) value).intValue();
        if (key == binding.getKeyCode()) return false;
        binding.setKeyCode(key);
        KeyBinding.resetKeyBindingArrayAndHash();
        return true;
      }

      public ConfigSnapshot.Display display() {
        return ConfigSnapshot.Display.SHOWN;
      }

      public void save() {
        Minecraft.getMinecraft().gameSettings.saveOptions();
      }

      public void openFallback() {}
    };
    return new ConfigSnapshot.Row(
        ConfigSnapshot.Kind.KEYBIND, "key:" + binding.getKeyDescription(), I18n.format(binding.getKeyDescription()),
        "Click, then press the key to use. Escape clears it.", Double.NaN, Double.NaN, Double.NaN, null, false,
        Integer.valueOf(binding.getKeyCodeDefault()), accessor);
  }

  private static String readable(String category) {
    String text = I18n.format(category);
    return text == null || text.isEmpty() ? category : text;
  }
}
