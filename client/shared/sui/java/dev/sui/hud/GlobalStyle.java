package dev.sui.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/**
 * The shared style of the HUD.
 *
 * <p>Modules can keep their own overrides.
 */
public final class GlobalStyle {
  private static final String[] NAMES = {
    "Background", "Background color", "Corner radius", "Padding", "Border", "Border color", "Chroma border",
    "Text color", "Chroma text", "Chroma speed", "Minecraft font", "Brackets"
  };

  private static final Map<String, Object> values = new HashMap<>();

  public static List<Setting<?>> build(List<AbstractHudModule> modules) {
    return controls(modules, null);
  }

  public static void readLegacy(List<AbstractHudModule> modules, com.google.gson.JsonObject saved) {
    for (Setting<?> value : controls(modules, saved)) remember(value);
  }

  public static void remember(Setting<?> setting) {
    for (String name : NAMES) if (name.equals(setting.name())) {
      values.put(name, setting.get());
      return;
    }
  }

  @SuppressWarnings("unchecked")
  private static List<Setting<?>> controls(List<AbstractHudModule> modules, com.google.gson.JsonObject legacy) {
    List<Setting<?>> out = new ArrayList<>();
    for (String name : NAMES) {
      Setting<?> source = null;
      String owner = null;
      for (AbstractHudModule m : modules) {
        for (Setting<?> s : m.settings()) if (s.name().equals(name)) { source = s; owner = m.name(); break; }
        if (source != null) break;
      }
      if (source == null) continue;
      if (legacy != null) {
        com.google.gson.JsonObject card = legacy.getAsJsonObject(owner);
        com.google.gson.JsonObject look = card == null ? null : card.getAsJsonObject("settings");
        if (look == null || !look.has(name)) continue;
      }
      Setting<?> copy = copyOf(source);
      if (copy != null) {
        if (legacy == null) {
          Setting<Object> typed = (Setting<Object>) copy;
          Object initial = source.defaultValue();
          if (name.equals("Background")) initial = true;
          else if (name.equals("Border color")) initial = 0xFFFFFFFF;
          else if (name.equals("Brackets")) initial = "When background is off";
          typed.makeDefault(initial);
          if (values.containsKey(name)) typed.set(values.get(name));
        }
        copy.setGroup(source.group());
        out.add(copy);
      }
    }
    return out;
  }

  @SuppressWarnings("unchecked")
  private static Setting<?> copyOf(Setting<?> s) {
    if (s instanceof Setting.Toggle) {
      Setting.Toggle c = new Setting.Toggle(s.name(), (Boolean) s.defaultValue(), s.tooltip());
      c.set((Boolean) s.get());
      return c;
    }
    if (s instanceof Setting.Slider) {
      Setting.Slider o = (Setting.Slider) s;
      Setting.Slider c = new Setting.Slider(o.name(), o.defaultValue(), o.min(), o.max(), o.step(), o.tooltip());
      c.set(o.get());
      return c;
    }
    if (s instanceof Setting.Color) {
      Setting.Color c = new Setting.Color(s.name(), (Integer) s.defaultValue(), s.tooltip());
      c.set((Integer) s.get());
      return c;
    }
    if (s instanceof Setting.Choice) {
      Setting.Choice o = (Setting.Choice) s;
      Setting.Choice c = Setting.tip(new Setting.Choice(o.name(), o.defaultValue(), o.choices().toArray(new String[0])), o.tooltip());
      c.set(o.get());
      return c;
    }
    return null;
  }

  /**
   * Apply a changed global setting to every module that has a setting of the same name and kind.
   */
  @SuppressWarnings("unchecked")
  public static void apply(Setting<?> global, List<AbstractHudModule> modules) {
    remember(global);
    for (AbstractHudModule m : modules)
      for (Setting<?> s : m.settings())
        if (s.name().equals(global.name()) && s.getClass() == global.getClass())
          ((Setting<Object>) s).set(global.get());
  }

  /**
   * Gives every module its own default look back, which differs between modules.
   */
  public static void reset(List<AbstractHudModule> modules) {
    for (Setting<?> global : build(modules))
      for (AbstractHudModule m : modules)
        for (Setting<?> s : m.settings())
          if (s.name().equals(global.name()) && s.getClass() == global.getClass()) s.reset();
    values.clear();
  }

  private GlobalStyle() {}
}
