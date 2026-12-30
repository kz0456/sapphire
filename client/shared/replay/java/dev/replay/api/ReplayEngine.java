package dev.replay.api;

public interface ReplayEngine {
  /**
   * Whether all parts started.
   *
   * <p>If not, calls to a missing part do nothing or fail while the others work.
   */
  boolean available();

  /**
   * Returns the error at startup, or null if everything is available.
   */
  ReplayError startupError();
  EngineSettings settings();

  /**
   * Change the settings.
   *
   * <p>These apply immediately and are saved off the client thread.
   */
  void settings(EngineSettings next);
  RecordingControl recording();
  Highlights highlights();
  Library library();
  Projects projects();
  Player player();
  Exporter exporter();
  FfmpegSetup ffmpeg();
  Thumbnails thumbnails();
  ResourcePacks resourcePacks();
  void addListener(EngineListener listener);
  void removeListener(EngineListener listener);
}
