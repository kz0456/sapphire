package dev.sui.gui;

import dev.sui.sapphire.Theme;

/**
 * Draws the outlines of the HUD editor. Colors include opacity so the two clients draw the same outlines.
 */
final class HudOutline {
  static final int GUIDE = 0xA4000000 | Theme.ACCENT;
  static final int HIDDEN_FILL = 0x9E000000 | Theme.INK;
  static final int HOVER_FILL = 0x30000000 | Theme.ACCENT;

  private HudOutline() {}

  static int color(boolean locked, boolean hovered, boolean visible) {
    if (locked) return 0xFF8A93A3;
    if (hovered) return 0xFF000000 | Theme.ACCENT;
    return visible ? 0x8C000000 | Theme.ACCENT : 0xFF5C6370;
  }
}
