package dev.replay.ui.kit;

/**
 * The scroll position of a list, which glides to its target.
 */
public final class Scroll {
  public float at, target, max;

  /**
   * Advance the scroll position.
   *
   * @param content The height of the content in canvas units.
   * @param view The height of the view in canvas units.
   */
  public void step(Ui ui, float content, float view) {
    max = Math.max(0, content - view);
    target = Math.max(0, Math.min(max, target));
    at = ui.approach(at, target, Look.GLIDE);
    if (at > max) at = max;
  }

  public void by(float units) {
    target = Math.max(0, Math.min(max, target + units));
  }

  /**
   * Scroll the range from {@code from} to {@code to} into view, or its start if it does not fit.
   */
  public void show(float from, float to, float view) {
    if (from < target) target = Math.max(0, from);
    else if (to > target + view) target = Math.min(from, to - view);
  }

  public void jump(float to) {
    at = target = to;
  }
}
