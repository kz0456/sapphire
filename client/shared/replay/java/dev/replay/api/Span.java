package dev.replay.api;

/**
 * A range of ticks which does not include its end.
 */
public final class Span extends Value {
  public final int start;
  public final int end;

  public Span(int start, int end) {
    this.start = start;
    this.end = Math.max(start, end);
  }

  public int length() {
    return end - start;
  }

  public boolean contains(double tick) {
    return tick >= start && tick < end;
  }

  @Override
  Object[] values() {
    return new Object[] {start, end};
  }
}
