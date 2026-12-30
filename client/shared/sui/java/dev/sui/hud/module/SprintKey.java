package dev.sui.hud.module;

import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

final class SprintKey {
  private SprintKey() { }

  static boolean physicallyDown(Minecraft mc) {
    int code = mc.gameSettings.keyBindSprint.getKeyCode();
    try {
      if (code == 0 || code >= 256) return false;
      return code < 0 ? Mouse.isButtonDown(code + 100) : Keyboard.isKeyDown(code);
    } catch (RuntimeException notReady) {
      return false;
    }
  }
}
