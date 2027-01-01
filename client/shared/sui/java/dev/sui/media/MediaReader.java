package dev.sui.media;

import java.util.Locale;

/**
 * Reads and controls what the system is playing.
 *
 * <p>Must be created, polled and closed on the same worker thread.
 */
interface MediaReader extends AutoCloseable {
  /**
   * Returns the current track, or null if there is none.
   */
  WindowsMedia.Track read(boolean includeArtwork);

  enum Control { PREVIOUS, TOGGLE, NEXT, SEEK }

  /**
   * Asks the player of the last read track to do something, without waiting for it.
   *
   * @param positionMs The new position for {@link Control#SEEK}.
   */
  void control(Control control, long positionMs);

  @Override void close();

  static MediaReader open() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux") ? new LinuxMedia() : new WindowsMedia();
  }
}
