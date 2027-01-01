package dev.sui.gui;

import dev.sui.Sui;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;

/**
 * Finds other keys bound to the same key or button.
 *
 * <p>The game hands a key to only one of its keybinds (the others on it stop working), and a module's key acts together
 * with whatever else is on it, so the key rows show it like Controls does.
 */
final class KeyClash {
  private KeyClash() {}

  private static boolean twins(Setting.Key key, Object self) {
    return key.twin != null && ("key:" + key.twin.getKeyDescription()).equals(self);
  }

  private static boolean onScreen(Object key) {
    return key instanceof Setting.Key && ((Setting.Key) key).onScreen;
  }

  /**
   * Returns the name of something else bound to a key, or null.
   *
   * @param self The setting of the asking row, or its "key:" id.
   */
  static String with(int code, Object self) {
    if (code == 0 || onScreen(self)) return null;
    try {
      for (KeyBinding binding : Minecraft.getMinecraft().gameSettings.keyBindings)
        if (binding.getKeyCode() == code && !(self instanceof Setting.Key && ((Setting.Key) self).twin == binding) && !("key:" + binding.getKeyDescription()).equals(self))
          return KeyText.words(I18n.format(binding.getKeyDescription()));
      if (Sui.hud() != null)
        for (AbstractHudModule m : Sui.hud().modules()) {
          if (m instanceof dev.sui.feature.FeatureModule && !((dev.sui.feature.FeatureModule) m).visible()) continue;
          for (Setting<?> s : m.settings())
            if (s != self && s instanceof Setting.Key && !onScreen(s) && ((Setting.Key) s).code() == code && !twins((Setting.Key) s, self)) return m.name();
        }
    } catch (Throwable ignored) {
      // mark nothing rather than letting the row fail.
    }
    return null;
  }
}
