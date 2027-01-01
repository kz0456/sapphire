package dev.replay.api;

public interface Thumbnails {
  /**
   * Returns the picture nearest to a tick. Never null.
   *
   * <p>Starts loading it if needed.
   */
  Thumbnail get(SourceId source, int tick);

  /**
   * Returns what {@link #get} shows as ARGB with the top row first, or null while it is not ready. Must not be changed.
   */
  int[] pixels(SourceId source, int tick);
}
