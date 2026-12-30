package dev.sui.input;

import java.lang.reflect.Method;
import org.lwjgl.input.Keyboard;

/**
 * Maps shortcuts to the letter printed on the key, so that Ctrl+Z is where the player's keyboard has its Z.
 *
 * <p>The window library names keys after their place on an American keyboard, which is right for walking but not for
 * shortcuts.
 */
public final class Letters {
  private static final int[] KEYS = {Keyboard.KEY_A, Keyboard.KEY_B, Keyboard.KEY_C, Keyboard.KEY_D, Keyboard.KEY_E, Keyboard.KEY_F, Keyboard.KEY_G,
      Keyboard.KEY_H, Keyboard.KEY_I, Keyboard.KEY_J, Keyboard.KEY_K, Keyboard.KEY_L, Keyboard.KEY_M, Keyboard.KEY_N, Keyboard.KEY_O, Keyboard.KEY_P,
      Keyboard.KEY_Q, Keyboard.KEY_R, Keyboard.KEY_S, Keyboard.KEY_T, Keyboard.KEY_U, Keyboard.KEY_V, Keyboard.KEY_W, Keyboard.KEY_X, Keyboard.KEY_Y,
      Keyboard.KEY_Z, Keyboard.KEY_MINUS, Keyboard.KEY_EQUALS, Keyboard.KEY_LBRACKET, Keyboard.KEY_RBRACKET, Keyboard.KEY_BACKSLASH,
      Keyboard.KEY_SEMICOLON, Keyboard.KEY_APOSTROPHE, Keyboard.KEY_GRAVE, Keyboard.KEY_COMMA, Keyboard.KEY_PERIOD, Keyboard.KEY_SLASH};

  /**
   * The same keys as SDL scancodes.
   */
  private static final int[] PLACES = {4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29,
      45, 46, 47, 48, 49, 51, 52, 53, 54, 55, 56};
  private static final String AMERICAN = "abcdefghijklmnopqrstuvwxyz-=[]\\;'`,./";

  private static Method typed;
  private static boolean unavailable;

  private Letters() {}

  /**
   * Returns the key an American keyboard has for what this one types, or the key itself if that is unclear.
   */
  public static int of(int key) {
    int at = index(key);
    if (at < 0 || unavailable) return key;
    try {
      if (typed == null) typed = Class.forName("org.lwjgl.sdl.SDLKeyboard").getMethod("SDL_GetKeyFromScancode", int.class, short.class, boolean.class);
      int[] types = new int[PLACES.length];
      for (int i = 0; i < types.length; i++) types[i] = (Integer) typed.invoke(null, PLACES[i], (short) 0, false);
      return of(at, types);
    } catch (ReflectiveOperationException | LinkageError notSdl) {
      // the old keyboard code already goes by the letters
      unavailable = true;
      return key;
    }
  }

  /**
   * Returns the key for one of {@code KEYS}.
   *
   * @param types What each of the keys types, in the order of {@code KEYS}.
   */
  static int of(int at, int[] types) {
    int letters = 0;
    for (int c : types) if (c >= 'a' && c <= 'z') letters |= 1 << c - 'a';
    // layouts such as Russian and Greek go by place, like in Windows
    if (letters != (1 << 26) - 1) return KEYS[at];
    int c = types[at], american = c < 128 ? AMERICAN.indexOf(c) : -1;
    if (american >= 0 && (at < 26 || american < 26)) return KEYS[american];
    return at < 26 ? Keyboard.KEY_NONE : KEYS[at];
  }

  private static int index(int key) {
    for (int i = 0; i < KEYS.length; i++) if (KEYS[i] == key) return i;
    return -1;
  }
}
