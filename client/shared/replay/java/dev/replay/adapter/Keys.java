package dev.replay.adapter;

/**
 * The bits of the held keys, and the keys of a press.
 */
public final class Keys {
  public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, JUMP = 16, SNEAK = 32, SPRINT = 64,
      ATTACK = 128, USE = 256;
  public static final int PRESSED_NONE = 0, PRESSED_ATTACK = 1, PRESSED_USE = 2;

  private Keys() {}
}
