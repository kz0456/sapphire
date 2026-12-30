package dev.replay.sound;

/**
 * Plays VOICE entries in the preview.
 *
 * <p>Must be called on the client thread.
 */
public interface VoicePlayer {
  /**
   * Play the payload of a VOICE entry, as {@code LogCursor} returns it.
   */
  void play(byte[] buf, int off, int len, float volume, double rate);

  /**
   * Stop playing because of a seek, a pause or the end.
   */
  void stop();
}
