package dev.replay.api;

import java.util.List;

/**
 * A clip the player can take with one key.
 *
 * <p>The id stays the same while the offer grows.
 */
public final class ClipOffer extends Value {
  public final int id;

  /**
   * The highlights with the oldest first. Never empty.
   */
  public final List<Highlight> highlights;
  public final int lengthTicks;
  public final int ticksLeft;

  public final int totalTicks;

  public ClipOffer(int id, List<Highlight> highlights, int lengthTicks, int ticksLeft, int totalTicks) {
    this.id = id;
    this.highlights = Limits.list(highlights);
    this.lengthTicks = lengthTicks;
    this.ticksLeft = ticksLeft;
    this.totalTicks = totalTicks;
  }

  @Override
  Object[] values() {
    return new Object[] {id, highlights, lengthTicks, ticksLeft, totalTicks};
  }
}
