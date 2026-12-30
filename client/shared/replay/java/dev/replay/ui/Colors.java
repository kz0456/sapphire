package dev.replay.ui;

import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Popup;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import java.awt.Color;
import java.util.Locale;

/**
 * A picker for any color. Has a square for its strength, strips for hue and opacity, and a field for its code.
 */
final class Colors extends Popup {
  interface Picked {
    void to(int argb, boolean done);
  }

  private static final float W = 168, SQUARE = 92;
  private final Picked picked;
  private final TextBox code = new TextBox(9);
  private float hue, strength, light, opacity;

  Colors(int argb, Picked picked) {
    this.picked = picked;
    code.only = "0123456789abcdefABCDEF#";
    read(argb);
    code.commit = text -> {
      String hex = text.replace("#", "").trim();
      if (hex.length() != 6 && hex.length() != 8) {
        write();
        return;
      }
      try {
        long value = Long.parseLong(hex, 16);
        int typed = hex.length() == 8 ? (int) value : Math.round(opacity * 255) << 24 | (int) value;
        read(typed);
        picked.to(typed, true);
      } catch (NumberFormatException wrong) {
        write();
      }
    };
  }

  private void read(int argb) {
    float[] hsb = Color.RGBtoHSB(argb >> 16 & 255, argb >> 8 & 255, argb & 255, null);
    if (hsb[1] > 0) hue = hsb[0];
    strength = hsb[1];
    light = hsb[2];
    opacity = (argb >>> 24) / 255F;
    write();
  }

  private int color() {
    return Math.round(opacity * 255) << 24 | Color.HSBtoRGB(hue, strength, light) & 0xFFFFFF;
  }

  private void write() {
    code.text(String.format(Locale.ROOT, "%06X", color() & 0xFFFFFF));
  }

  private void tell(boolean done) {
    write();
    picked.to(color(), done);
  }

  private static float part(float at, float from, float length) {
    return Math.max(0, Math.min(1, (at - from) / length));
  }

  @Override
  protected float width(Ui ui) {
    return W;
  }

  @Override
  protected float height(Ui ui) {
    return SQUARE + 74;
  }

  @Override
  protected void draw(Ui ui, float x, float y) {
    ui.block(this, x, y, W, height(ui));
    float left = x + 8, top = y + 8, wide = W - 16;
    int pure = Color.HSBtoRGB(hue, 1, 1);
    ui.beginShapes();
    ui.quad(left, top, -1, left, top + SQUARE, -1, left + wide, top + SQUARE, pure, left + wide, top, pure);
    ui.quad(left, top, 0, left, top + SQUARE, 0xFF000000, left + wide, top + SQUARE, 0xFF000000, left + wide, top, 0);
    ui.endShapes();
    float cx = left + strength * wide, cy = top + (1 - light) * SQUARE;
    ui.fill(cx - 5, cy - 5, 10, 10, 5, 0xFF000000);
    ui.fill(cx - 4, cy - 4, 8, 8, 4, -1);
    ui.fill(cx - 3, cy - 3, 6, 6, 3, color() | 0xFF000000);
    float squareTop = top;
    ui.zone("colour square", left, top, wide, SQUARE).press(() -> square(ui.mx, ui.my, left, squareTop, wide, false)).click(() -> tell(true))
        .drag((dx, dy, done) -> square(dx, dy, left, squareTop, wide, done));
    top += SQUARE + 7;
    ui.beginShapes();
    for (int i = 0; i < 6; i++) {
      int a = Color.HSBtoRGB(i / 6F, 1, 1), b = Color.HSBtoRGB((i + 1) / 6F, 1, 1);
      float x1 = left + wide * i / 6, x2 = left + wide * (i + 1) / 6;
      ui.quad(x1, top, a, x1, top + 8, a, x2, top + 8, b, x2, top, b);
    }
    ui.endShapes();
    strip(ui, "hue strip", left, top, wide, hue, v -> hue = Math.min(0.9999F, v));
    top += 14;
    int solid = color() | 0xFF000000;
    ui.fill(left, top, wide, 8, 0, 0xFF0C0E12);
    ui.beginShapes();
    ui.quad(left, top, solid & 0xFFFFFF, left, top + 8, solid & 0xFFFFFF, left + wide, top + 8, solid, left + wide, top, solid);
    ui.endShapes();
    strip(ui, "opacity strip", left, top, wide, opacity, v -> opacity = v);
    top += 15;
    ui.fill(left, top, 21, 21, 5, color());
    ui.outline(left, top, 21, 21, 5, 0x30FFFFFF);
    ui.text("#", left + 29, top + 10.5F, Look.DIM);
    ui.field(code, left + 38, top, 64, 21, null);
    String seen = Math.round(opacity * 100) + "%";
    ui.right(seen, left + wide, top + 10.5F, 10, Look.MUTED);
  }

  private interface Part {
    void to(float value);
  }

  private void strip(Ui ui, String id, float left, float top, float wide, float value, Part set) {
    float at = left + value * wide;
    ui.fill(at - 3, top - 2, 6, 12, 2, 0xFF000000);
    ui.fill(at - 2, top - 1, 4, 10, 1.5F, -1);
    ui.zone(id, left - 3, top - 3, wide + 6, 14).press(() -> {
      set.to(part(ui.mx, left, wide));
      tell(false);
    }).click(() -> tell(true)).drag((dx, dy, done) -> {
      set.to(part(dx, left, wide));
      tell(done);
    });
  }

  private void square(float px, float py, float left, float top, float wide, boolean done) {
    strength = part(px, left, wide);
    light = 1 - part(py, top, SQUARE);
    tell(done);
  }
}
