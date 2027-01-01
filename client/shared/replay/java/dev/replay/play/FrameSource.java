package dev.replay.play;

import dev.replay.api.CameraPose;
import dev.replay.api.Project;

/**
 * Provides the frames of an export.
 *
 * <p>Must be used from the client thread.
 */
public interface FrameSource {
  void begin(Project project, Runnable eachLoop);

  /**
   * Start seeking to the first picture of a clip.
   *
   * @param fresh Whether to always take the same route, so that every export gets the same picture. Otherwise the world
   *     runs on from where it is, for a clip that begins where the one before ended.
   */
  void prepare(int clipIndex, int sourceTick, boolean fresh);

  /**
   * Returns whether the picture is ready.
   *
   * <p>Call this once per loop until it returns true.
   */
  boolean ready();

  /**
   * Advance to a source tick. This only goes forward.
   */
  void advanceTo(double sourceTick);
  float partial();

  /**
   * Returns the camera, or null for the player's view.
   */
  CameraPose pose();

  /**
   * Returns where the sound is heard from: the camera, or the player's own head for the player's view.
   *
   * <p>As in the game, third person and freelook only move the picture.
   */
  CameraPose ears();

  /**
   * Restore the project, playhead and view of the session.
   */
  void end();
}
