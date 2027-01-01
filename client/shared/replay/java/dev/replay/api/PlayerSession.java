package dev.replay.api;

import java.util.List;

public interface PlayerSession {
  Project project();

  /**
   * Update the project after an edit.
   *
   * <p>The picture changes by itself. This only seeks if the visible place changed.
   */
  void project(Project next);

  /**
   * Returns the current time in timeline ticks.
   */
  double time();
  int duration();

  /**
   * Returns the index of the clip under the playhead, or -1 if there is none.
   */
  int clipIndex();
  int sourceTick();

  /**
   * Seek to exactly this tick.
   */
  void seek(double timelineTick);

  /**
   * Seek while dragging, where only the newest call counts.
   *
   * <p>{@link #seek} should be called on release.
   */
  void scrub(double timelineTick);

  /**
   * Whether the picture belongs to {@link #time()}.
   */
  boolean settled();

  /**
   * Returns the progress of a seek from 0 to 1, which is 1 when settled.
   */
  double seekProgress();

  /**
   * Whether the clip's resource packs are being loaded. The game freezes for a moment while this happens.
   */
  boolean loadingPacks();

  /**
   * Whether closing it loads the player's own resource packs again, during which the game freezes as well.
   */
  boolean loadsPacksOnClose();

  boolean playing();
  void play();
  void pause();
  double rate();

  /**
   * Set the playback rate from -8 to 8, which must not be 0. Applied on top of the clip's speed.
   */
  void rate(double rate);

  /**
   * Set the span to loop, or null to play to the end and pause.
   */
  void loop(Span timelineSpanOrNull);

  ViewOptions view();
  void view(ViewOptions next);

  /**
   * Show the motion blur and the colors of a video with these settings, or neither if null.
   */
  void style(ExportSettings next);

  /**
   * Set the size of the preview in pixels.
   */
  void frameSize(int width, int height);

  /**
   * Returns the current picture. Never null. While seeking this is the last good picture.
   */
  SceneFrame frame();

  /**
   * Set the painter for titles, or null for the built-in one.
   */
  void titlePainter(TitlePainter painter);
  boolean muted();
  void muted(boolean muted);

  FreeCamera freeCamera();

  /**
   * Returns the pose the picture shows now.
   */
  CameraPose shownPose();

  /**
   * Returns the pose of the recorded player's eye.
   */
  CameraPose playerPose();

  /**
   * Returns the pose on the camera path, or null if the player's view is used there.
   *
   * <p>This is cheap enough to draw the path with.
   */
  CameraPose pathPose(int clipIndex, double sourceTick);

  /**
   * Returns the problems which were skipped with the newest last. At most 50 are kept.
   */
  List<ReplayError> problems();

  /**
   * Unload the replay.
   *
   * <p>The replay module does not open a screen itself.
   *
   * @param after Invoked after the replay was unloaded.
   */
  void close(Runnable after);
}
