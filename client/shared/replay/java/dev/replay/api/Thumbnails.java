package dev.replay.api;

public interface Thumbnails {
  /**
   * Returns the picture nearest to a tick. Never null.
   *
   * <p>Starts loading it if needed.
   */
  Thumbnail get(SourceId source, int tick);
}
