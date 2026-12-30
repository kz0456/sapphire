package dev.replay.api;

/**
 * What an export will need.
 */
public final class ExportEstimate extends Value {
  public final long minBytes;
  public final long maxBytes;
  public final long tempBytes;
  public final long freeBytes;

  /**
   * The estimated duration, or -1 if unknown.
   */
  public final long seconds;
  public final int frames;

  /**
   * The reason why the export cannot start, or null if it can.
   */
  public final ReplayError problem;

  public ExportEstimate(long minBytes, long maxBytes, long tempBytes, long freeBytes, long seconds, int frames,
      ReplayError problem) {
    this.minBytes = minBytes;
    this.maxBytes = maxBytes;
    this.tempBytes = tempBytes;
    this.freeBytes = freeBytes;
    this.seconds = seconds;
    this.frames = frames;
    this.problem = problem;
  }

  @Override
  Object[] values() {
    return new Object[] {minBytes, maxBytes, tempBytes, freeBytes, seconds, frames, problem};
  }
}
