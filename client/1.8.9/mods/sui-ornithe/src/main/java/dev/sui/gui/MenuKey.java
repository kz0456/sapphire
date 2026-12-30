package dev.sui.gui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

/**
 * The key that opens the module menu.
 *
 * <p>The same key closes the menu, which ModuleMenu handles.
 */
public final class MenuKey {
  public static final String DESCRIPTION = "Open Sapphire module menu";
  private static KeyBinding binding;

  private MenuKey() {}

  /**
   * Adds keys to the game's list with the codes saved in options.txt, which the game read before they existed.
   *
   * <p>They keep their defaults when the file cannot be read.
   */
  public static void register(GameSettings settings, File options, KeyBinding... keys) {
    try {
      // only the ASCII "key_<description>:<code>" lines matter, so the encoding of the file does not
      if (options.isFile())
        for (String line : new String(Files.readAllBytes(options.toPath()), StandardCharsets.ISO_8859_1).split("\r?\n"))
          for (KeyBinding key : keys) {
            String prefix = "key_" + key.getKeyDescription() + ":";
            if (line.startsWith(prefix))
              try {
                key.setKeyCode(Integer.parseInt(line.substring(prefix.length()).trim()));
              } catch (NumberFormatException ignored) {
                // a line edited by hand, which keeps the default
              }
          }
    } catch (Throwable unreadable) {
      System.err.println("[SUI] Could not read saved key codes from " + options + ": " + unreadable);
    }
    KeyBinding[] old = settings.keyBindings;
    KeyBinding[] all = Arrays.copyOf(old, old.length + keys.length);
    System.arraycopy(keys, 0, all, old.length, keys.length);
    settings.keyBindings = all;
    KeyBinding.resetKeyBindingArrayAndHash();
  }

  public static void use(KeyBinding menu) {
    binding = menu;
  }

  /**
   * Returns the current code of the menu key, or 0 when it is unbound or not registered yet.
   */
  public static int code() {
    KeyBinding key = binding;
    return key == null ? 0 : key.getKeyCode();
  }

  /**
   * Returns the binding code of a key event like the game's key loop and Controls.
   *
   * <p>A key without a code of its own is its character + 256.
   */
  public static int codeOf(char c, int key) {
    return key != 0 ? key : c > 0 ? c + 256 : 0;
  }

  /**
   * Opens the menu when the key was pressed in the game.
   *
   * <p>Must be called once per tick, after the game has read its input. Every press is read here so that none can open the
   * menu later, and one from the tick in which a screen opened is ignored.
   */
  public static void tick(Minecraft mc) {
    KeyBinding key = binding;
    if (key == null) return;
    boolean pressed = false;
    while (key.isPressed()) pressed = true;
    if (pressed && mc.currentScreen == null) mc.displayGuiScreen(new ModuleMenu());
  }
}
