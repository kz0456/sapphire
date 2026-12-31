package dev.sui.media;

import java.util.Locale;

/**
 * Reads what the system is playing.
 *
 * <p>Must be created, polled and closed on the same worker thread.
 */
interface MediaReader extends AutoCloseable {
  /**
   * Returns the current track, or null if there is none.
   */
  WindowsMedia.Track read(boolean includeArtwork);

  @Override void close();

  static MediaReader open() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux") ? new LinuxMedia() : new WindowsMedia();
  }
}
