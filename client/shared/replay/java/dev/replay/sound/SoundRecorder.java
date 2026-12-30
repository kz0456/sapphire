package dev.replay.sound;

import dev.replay.api.CameraPose;
import dev.replay.api.ExportSettings;
import dev.replay.api.Job;
import dev.replay.api.Project;
import java.io.File;

/**
 * Logs and mixes the sound of an export.
 *
 * <p>Must be called on the client thread.
 */
public interface SoundRecorder {
  /**
   * Write exactly this many samples as 48 kHz stereo in 32-bit float, little-endian.
   *
   * <p>If {@code microphone} is null, everything is mixed into {@code pcm}. Otherwise {@code pcm} gets the game and
   * {@code microphone} the voice in the same format and length, and the caller mixes them. The voice is only written if
   * somebody spoke.
   */
  void begin(Project project, ExportSettings settings, long samples, File pcm, File microphone);

  /**
   * Invoked once per output frame.
   *
   * @param listener Where the ears are, which is never null.
   */
  void frame(long samplePosition, int clipIndex, CameraPose listener);

  /**
   * Invoked when the world jumps to another moment.
   */
  void jump();

  /**
   * Add the payload of a VOICE entry at the current moment of the replay.
   */
  void voice(byte[] payload);

  /**
   * Whether a clip begins where the one before it ends, in which case the world and its sounds simply run on.
   */
  static boolean goesOn(Project project, int clip) {
    return Film.goesOn(project, clip);
  }

  /**
   * Finish the sound.
   *
   * @return A job with the number of samples written.
   */
  Job<Long> finish();

  /**
   * Whether the last mix came from the simple mixer because OpenAL was not usable.
   *
   * <p>Can be called on any thread.
   */
  boolean simple();
  void abort();
}
