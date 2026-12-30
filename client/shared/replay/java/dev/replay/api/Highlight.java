package dev.replay.api;

/**
 * A moment that is worth a clip.
 */
public final class Highlight extends Value {
  public final HighlightKind kind;

  /**
   * The tick in the source recording.
   */
  public final int tick;
  public final int argb;

  /**
   * The text of a marker, otherwise empty.
   */
  public final String label;

  /**
   * The hits of a combo, otherwise 1.
   */
  public final int count;

  public Highlight(HighlightKind kind, int tick, int argb, String label, int count) {
    this.kind = kind;
    this.tick = tick;
    this.argb = argb;
    this.label = Limits.text(label, 200);
    this.count = count;
  }

  @Override
  Object[] values() {
    return new Object[] {kind, tick, argb, label, count};
  }
}
