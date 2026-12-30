package dev.replay.api;

import java.util.List;

public final class SourceDetails extends Value {
  public final LibraryItem item;

  /**
   * The highlights, sorted by tick.
   */
  public final List<Highlight> highlights;
  public final List<Span> takes;

  /**
   * The spans in which a menu was open.
   */
  public final List<Span> screens;
  public final List<Span> damaged;

  /**
   * The activity from 0 to 1 for every 10 ticks since {@code startTick}.
   *
   * <p>The array is shared and must not be changed.
   */
  public final float[] activity;
  public final int recordedWidth;
  public final int recordedHeight;

  public SourceDetails(LibraryItem item, List<Highlight> highlights, List<Span> takes, List<Span> screens,
      List<Span> damaged, float[] activity, int recordedWidth, int recordedHeight) {
    this.item = item;
    this.highlights = Limits.list(highlights);
    this.takes = Limits.list(takes);
    this.screens = Limits.list(screens);
    this.damaged = Limits.list(damaged);
    this.activity = activity;
    this.recordedWidth = recordedWidth;
    this.recordedHeight = recordedHeight;
  }

  @Override
  Object[] values() {
    return new Object[] {item, highlights, takes, screens, damaged, activity, recordedWidth, recordedHeight};
  }
}
