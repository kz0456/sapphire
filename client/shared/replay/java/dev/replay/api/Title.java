package dev.replay.api;

public final class Title extends Value {
  public enum Back { NONE, BOX, ROUNDED }

  /**
   * The id, which is unique in the project.
   */
  public final int id;
  public final int start;
  public final int end;

  /**
   * The text with up to 200 characters. Can contain line breaks.
   */
  public final String text;

  /**
   * The center from 0 to 1.
   */
  public final float x;
  public final float y;

  /**
   * The size from 0.02 to 0.25 of the height.
   */
  public final float size;

  /**
   * The color including its opacity.
   */
  public final int argb;
  public final Back back;

  /**
   * The length of the fade in and out in ticks, from 0 to 40.
   */
  public final int fade;

  public Title(int id, int start, int end, String text, float x, float y, float size, int argb, Back back, int fade) {
    this.id = id;
    this.start = Math.max(0, start);
    this.end = Math.max(this.start + 1, end);
    this.text = Limits.text(text, 200);
    this.x = Limits.clamp(x, 0, 1, 0.5F);
    this.y = Limits.clamp(y, 0, 1, 0.9F);
    this.size = Limits.clamp(size, 0.02F, 0.25F, 0.06F);
    this.argb = argb;
    this.back = back == null ? Back.NONE : back;
    this.fade = Limits.clamp(fade, 0, 40);
  }

  public Title withId(int id) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withStart(int start) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withEnd(int end) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withText(String text) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withX(float x) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withY(float y) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withSize(float size) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withArgb(int argb) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withBack(Back back) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  public Title withFade(int fade) {
    return new Title(id, start, end, text, x, y, size, argb, back, fade);
  }

  /**
   * Returns the opacity from 0 to 1 at a timeline tick.
   *
   * <p>This is 0 outside of the title, and rises and falls during the fade.
   */
  public float opacity(double tick) {
    if (tick < start || tick >= end) return 0;
    double ramp = Math.min(fade, (end - start) / 2.0);
    return ramp <= 0 ? 1 : (float) Math.min(1, Math.min(tick - start, end - tick) / ramp);
  }

  @Override
  Object[] values() {
    return new Object[] {id, start, end, text, x, y, size, argb, back, fade};
  }
}
