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

  enum Control { PREVIOUS, TOGGLE, NEXT, SEEK, VOLUME }

  final class Volume {
    /**
     * Whether the volume is read, which the player can turn off.
     */
    static volatile boolean read = true;

    private Volume() {}
  }

  /**
   * Asks the player of the last read track to do something, without waiting for it.
   *
   * @param value The new position in milliseconds for {@link Control#SEEK}, or the volume in thousandths for
   *     {@link Control#VOLUME}.
   */
  void control(Control control, long value);

  @Override void close();

  static MediaReader open() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux") ? new LinuxMedia() : new WindowsMedia();
  }
}
