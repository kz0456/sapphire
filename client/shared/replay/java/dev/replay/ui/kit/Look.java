package dev.replay.ui.kit;

/**
 * The colors and durations, which match Sapphire's Mods page.
 */
public final class Look {
  public static final int INK = 0xFF08090C, PANEL = 0xFF111419, HEADER = 0xFF0D1015, FIELD = 0xFF090C10, POPUP = 0xFF1B2029,
      MODAL = 0xFF14161B;
  public static final int LINE = 0xFF262B33, OUTLINE = 0xFF303640, HAIR = 0x14FFFFFF;
  public static final int TILE = 0xFF191D24, TILE_HOT = 0xFF202630, TILE_EDGE = 0xFF262C37, TILE_EDGE_HOT = 0xFF495369;
  public static final int TEXT = 0xFFF2F4F8, SOFT = 0xFFDDE1E8, MUTED = 0xFFA8AEBB, DIM = 0xFF727987, HEADING = 0xFF97A2B5;
  public static final int ACCENT = 0xFF4F8DFF, ACCENT_SOFT = 0xFF8DB8FF, DANGER = 0xFFF2848F, WARN = 0xFFFFC46B, GOOD = 0xFF7EDC9B;
  public static final int CLEAR = 0x00FFFFFF;

  public static final float OPEN = 0.26F, CLOSE = 0.12F, PAGE = 0.2F, HOVER = 0.26F, HOVER_OUT = 0.26F, SWITCH = 0.14F, GLIDE = 0.22F,
      POP = 0.14F, TIP_DELAY = 0.4F, TIP_FADE = 0.12F, ENTER = 0.24F, STAGGER = 0.014F;

  private Look() {}

  public static int mix(int from, int to, float t) {
    if (t <= 0) return from;
    if (t >= 1) return to;
    // a clear end has no color of its own: fading a dark plate in from "clear white" flashed light on the way
    if (from >>> 24 == 0) from = to & 0xFFFFFF;
    else if (to >>> 24 == 0) to = from & 0xFFFFFF;
    int out = 0;
    for (int shift = 0; shift <= 24; shift += 8) {
      int f = from >>> shift & 255, s = to >>> shift & 255;
      out |= Math.round(f + (s - f) * t) << shift;
    }
    return out;
  }

  public static int alpha(int color, float opacity) {
    return Math.round((color >>> 24) * Math.max(0, Math.min(1, opacity))) << 24 | color & 0xFFFFFF;
  }

  public static float settle(float t) {
    t = 1 - Math.max(0, Math.min(1, t));
    return 1 - t * t * t;
  }

  /**
   * An easing that goes slightly past its target and returns.
   */
  public static float spring(float t) {
    if (t <= 0) return 0;
    if (t >= 1) return 1;
    float u = t - 1;
    return 1 + 2.2F * u * u * u + 1.2F * u * u;
  }
}
