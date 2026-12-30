package dev.sui.sapphire;

/**
 * Sapphire's colors as RGB, and the durations of its animations.
 */
public final class Theme {
  public static final int INK = 0x08090C, PANEL = 0x0B0C10, RAISED = 0x14161B;
  public static final int TEXT = 0xF2F4F8, MUTED = 0xA8AEBB, DIM = 0x727987;
  public static final int ACCENT = 0x4F8DFF, ACCENT_SOFT = 0x8DB8FF, DANGER = 0xF2848F;

  /**
   * The durations in seconds.
   *
   * <p>Hovers are quick, while panels and the logo settle slowly.
   */
  public static final double HOVER = .13, HOVER_OUT = .22, REVEAL = .26;

  private Theme() {}

  /**
   * An exponential ease-out, which arrives fast and settles slowly without overshooting.
   */
  public static float out(float progress) {
    if (progress <= 0) return 0;
    if (progress >= 1) return 1;
    return 1 - (float) Math.pow(2, -10 * progress);
  }

  /**
   * A quadratic ease in and out.
   */
  public static float ease(float progress) {
    progress = Math.max(0, Math.min(1, progress));
    return progress < 0.5F ? 2 * progress * progress : -1 + (4 - 2 * progress) * progress;
  }
}
