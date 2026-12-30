package dev.sui.input;

/**
 * When the toggled states of the Toggle sprint module apply, and which click a pressed key is.
 *
 * <p>Uses no game classes.
 */
public final class InputRules {
  /**
   * The results of {@link #click}.
   */
  public static final int NONE = 0, LEFT = 1, RIGHT = 2;

  private InputRules() {}

  /**
   * Whether the toggled sneak keeps the player sneaking.
   *
   * <p>It does not while flying, where the sneak key flies down, or while a screen is open, except in chat or if the
   * player keeps it in screens (never on Hypixel).
   */
  public static boolean sneakApplies(boolean toggled, boolean flying, boolean screenOpen, boolean chat, boolean keepInScreens,
      boolean hypixel) {
    if (!toggled || flying) return false;
    return !screenOpen || chat || keepInScreens && !hypixel;
  }

  /**
   * Whether the sprint key is held for the player, either toggled or always.
   *
   * <p>An open screen releases every key.
   */
  public static boolean sprintHeld(boolean toggled, boolean always, boolean screenOpen) {
    return (toggled || always) && !screenOpen;
  }

  /**
   * Returns which click a pressed key is for the CPS count.
   *
   * <p>This is the attack key or the use key while no screen is open.
   */
  public static int click(int keyCode, int attackCode, int useCode, boolean screenOpen) {
    if (keyCode == 0 || screenOpen) return NONE;
    return keyCode == attackCode ? LEFT : keyCode == useCode ? RIGHT : NONE;
  }
}
