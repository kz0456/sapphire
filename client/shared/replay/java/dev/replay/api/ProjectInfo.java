package dev.replay.api;

public final class ProjectInfo extends Value {
  public final String name;
  public final long changedMillis;
  public final int duration;
  public final int clips;

  /**
   * The file to show as the cover, or null if the project is empty.
   */
  public final SourceId cover;
  public final int coverTick;

  public ProjectInfo(String name, long changedMillis, int duration, int clips, SourceId cover, int coverTick) {
    this.name = name;
    this.changedMillis = changedMillis;
    this.duration = duration;
    this.clips = clips;
    this.cover = cover;
    this.coverTick = coverTick;
  }

  @Override
  Object[] values() {
    return new Object[] {name, changedMillis, duration, clips, cover, coverTick};
  }
}
