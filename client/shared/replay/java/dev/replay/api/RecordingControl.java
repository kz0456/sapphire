package dev.replay.api;

public interface RecordingControl {
  RecorderStatus status();

  /**
   * Start a recording.
   *
   * @return The error, or null if it was started.
   */
  ReplayError start();

  /**
   * Finish the file. {@code recordingFinished} is invoked afterwards.
   */
  ReplayError stop();
  void pause();
  void resume();

  /**
   * Delete the file.
   *
   * <p>The UI has to ask for confirmation beforehand.
   */
  void cancel();

  /**
   * Save the last {@link EngineSettings#clipTicks} as a clip.
   *
   * <p>Another call within 8 ticks doubles the length of the same clip. {@code clipSaved} or {@code clipFailed} is invoked
   * afterwards.
   *
   * @return The error, or null if it was accepted.
   */
  ReplayError clip();
  ReplayError clip(int lengthTicks);

  /**
   * Adds a marker at the current tick.
   */

  /**
   * Add a marker.
   *
   * @param label The text of the marker. Empty for a plain one.
   */
  ReplayError mark(String label);
}
