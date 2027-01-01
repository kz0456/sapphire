package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Dialog;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;

/**
 * Shows every key of the editor on one page.
 */
final class Shortcuts extends Dialog {
  private static final String[][][] GROUPS = {
      {{"Playback"}, {"Play or pause", "Space, K"}, {"Back, faster", "J"}, {"Forward, faster", "L"}, {"One tick", "Left, Right"}, {"One second", "Shift+Left, Right"},
          {"Previous, next cut", "Up, Down"}, {"Previous, next highlight", "PgUp, PgDn"}, {"Start, end", "Home, End"}, {"Mute", "M"}},
      {{"Timeline"}, {"Zoom", "+, -"}, {"Zoom at the mouse", "Ctrl+Wheel"}, {"See everything", "\\, Shift+Z"}, {"Move the view", "Wheel, middle drag"},
          {"Snapping", "N"}, {"No snapping", "hold Shift"}, {"Pick several", "Shift+Click, drag"}, {"Video start, end", "Shift+I, Shift+O"}, {"Whole project", "Shift+X"}},
      {{"Editing"}, {"Split", "S, Ctrl+K, Ctrl+B"}, {"Blade", "B, C"}, {"Select", "V, A"}, {"Trim start, end", "Q, W"}, {"Delete", "Del"}, {"Copy, cut, paste", "Ctrl+C, X, V"},
          {"Duplicate", "Ctrl+D"}, {"Undo, redo", "Ctrl+Z, Ctrl+Y"}, {"Select all", "Ctrl+A"}, {"Clear the timeline", "Ctrl+Del"}, {"Add title", "T"}, {"Save", "Ctrl+S"}, {"Export", "Ctrl+E"}, {"Side panel", "Tab"}},
      {{"Camera"}, {"Free camera", "F"}, {"Add key", "I"}, {"Previous, next key", "[, ]"}, {"Fly", "W A S D"}, {"Up, down", "Space, Shift"}, {"Faster", "Ctrl"},
          {"Tilt", "Q, E, Alt+Wheel"}, {"Zoom", "Z, X, Ctrl+Wheel"}, {"Level", "R"}, {"Speed", "Wheel"}, {"Free the mouse", "Esc"}}};
  private float row = 15.5F;

  Shortcuts(ClipsScreen screen) {
    super(screen, "Shortcuts", "");
    wide(640);
    answer("Close", Ui.RAISED, null);
  }

  private static int rows() {
    return Math.max(GROUPS[0].length, GROUPS[1].length) + Math.max(GROUPS[2].length, GROUPS[3].length);
  }

  @Override
  protected float extra(Ui ui) {
    row = Math.min(15.5F, (ui.h - 104) / rows());
    return rows() * row + 22;
  }

  @Override
  protected void drawExtra(Ui ui, float x, float y, float w) {
    float column = (w - 28) / 2;
    for (int g = 0; g < 4; g++) {
      float left = x + g % 2 * (column + 28), top = y + (g < 2 ? 0 : Math.max(GROUPS[0].length, GROUPS[1].length) * row + 12);
      for (int i = 0; i < GROUPS[g].length; i++) {
        String[] key = GROUPS[g][i];
        float cy = top + (i + 0.5F) * row;
        if (i == 0) ui.text("§l" + key[0], left, cy, 10, Look.HEADING);
        else {
          ui.text(ui.trim(T.in("clips", key[0]), column - 6 - ui.width(key[1], 9.5F), 9.5F), left, cy, 9.5F, Look.SOFT);
          ui.right(key[1], left + column, cy, 9.5F, Look.ACCENT_SOFT);
        }
      }
    }
  }
}
