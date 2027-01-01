package dev.sui.gui;

import java.util.Locale;

/**
 * Where the player's own background is on the screen and how large it is.
 *
 * <p>Nothing of it is in pixels, so it stays in place when the window changes.
 */
public final class BackgroundPlace {
  /**
   * The largest size, where 1 just fills the screen.
   */
  static final float LARGEST = 5;

  /**
   * How far the middle is from the middle of the screen, from -1 to 1, where an edge of the picture meets one of the
   * screen at either end.
   */
  private float x, y;
  private float size = 1;

  /**
   * Returns the place that was written to the options, or the normal one.
   */
  static BackgroundPlace read(String text) {
    BackgroundPlace place = new BackgroundPlace();
    try {
      String[] parts = text.split(" ");
      float x = Float.parseFloat(parts[0]), y = Float.parseFloat(parts[1]), size = Float.parseFloat(parts[2]);
      if (x >= -1 && x <= 1 && y >= -1 && y <= 1 && size > 0 && size <= LARGEST) {
        place.x = x;
        place.y = y;
        place.size = size;
      }
    } catch (RuntimeException unreadable) {
      // the picture is shown in its normal place
    }
    return place;
  }

  String write() { return String.format(Locale.ROOT, "%.4f %.4f %.4f", x, y, size); }

  void center() {
    x = y = 0;
    size = 1;
  }

  boolean centered() { return x == 0 && y == 0 && size == 1; }

  float size() { return size; }

  /**
   * Returns the size at which the whole picture is visible.
   */
  static float smallest(float aspect, float width, float height) {
    float screen = width / height;
    return Math.min(aspect / screen, screen / aspect);
  }

  /**
   * Returns the left and top edge, the width and the height of a picture on a screen.
   */
  float[] box(float aspect, float width, float height) {
    float w = Math.max(width, height * aspect) * Math.max(size, smallest(aspect, width, height)), h = w / aspect;
    return new float[] {(width - w) / 2 + x * room(w, width), (height - h) / 2 + y * room(h, height), w, h};
  }

  private static float room(float picture, float screen) { return Math.abs(picture - screen) / 2; }

  void move(float dx, float dy, float aspect, float width, float height) {
    float[] box = box(aspect, width, height);
    put(box[0] + dx, box[1] + dy, box[2], box[3], width, height);
  }

  /**
   * Changes the size while the point of the picture at (px, py) stays where it is.
   */
  void resize(float to, float px, float py, float aspect, float width, float height) {
    float[] old = box(aspect, width, height);
    size = Math.max(smallest(aspect, width, height), Math.min(LARGEST, to));
    float[] box = box(aspect, width, height);
    float by = box[2] / old[2];
    put(px - (px - old[0]) * by, py - (py - old[1]) * by, box[2], box[3], width, height);
  }

  private void put(float left, float top, float w, float h, float width, float height) {
    x = part(left - (width - w) / 2, room(w, width));
    y = part(top - (height - h) / 2, room(h, height));
  }

  private static float part(float shift, float room) { return room < .01f ? 0 : Math.max(-1, Math.min(1, shift / room)); }
}
