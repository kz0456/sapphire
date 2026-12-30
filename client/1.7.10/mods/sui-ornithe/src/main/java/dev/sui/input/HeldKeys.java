package dev.sui.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * Restores the keys that are held when a screen closes.
 *
 * <p>1.7.10 releases every key binding when a screen opens and only notices a key again when it goes down. Only the held
 * flag changes, never the press counter, so nothing that reacts to a press fires again. Mouse buttons and unbound
 * bindings are left alone.
 */
public final class HeldKeys {
  /**
   * The highest LWJGL keyboard code.
   *
   * <p>Mouse buttons are negative and 0 is unbound.
   */
  private static final int LAST_KEY = 255;

  private HeldKeys() {}

  /**
   * Gives every binding the held state of its key.
   *
   * <p>Must be called once the game has focus again after a screen closed.
   */
  public static void matchKeyboard(Minecraft mc) {
    if (mc == null || mc.gameSettings == null || mc.currentScreen != null || !mc.inGameHasFocus) return;
    if (!Keyboard.isCreated()) return;
    KeyBinding[] bindings = mc.gameSettings.keyBindings;
    if (bindings == null) return;
    for (int i = 0; i < bindings.length; i++) {
      KeyBinding binding = bindings[i];
      if (binding == null) continue;
      int code = binding.getKeyCode();
      if (code < 1 || code > LAST_KEY) continue;
      KeyBinding.setKeyBindState(code, Keyboard.isKeyDown(code));
    }
  }
}
