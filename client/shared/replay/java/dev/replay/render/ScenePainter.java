package dev.replay.render;

import dev.replay.api.CameraPose;
import dev.replay.api.ExportSettings;
import dev.replay.api.Project;
import dev.replay.api.SceneFrame;
import dev.replay.api.TitlePainter;
import dev.replay.api.ViewOptions;

/**
 * Draws the preview into its own picture.
 *
 * <p>Must be called on the client thread.
 */
public interface ScenePainter {
  void size(int width, int height);

  /**
   * The moment that is drawn, and those shortly before it.
   */
  interface Moments {
    /**
     * Go back from the moment that is drawn by a number of recorded ticks, where 0 returns to it.
     */
    void back(double ticks);
    float partial();

    /**
     * The camera, or null for the player's view.
     */
    CameraPose pose();
  }

  /**
   * Draw the loaded world, followed by the fades and titles of a timeline tick.
   *
   * @param style The settings of the video whose blur and colors are used, or null for neither.
   * @param passed The seconds of the timeline since the picture before this one, or 0 if that one was somewhere else.
   */
  SceneFrame draw(Moments moments, ViewOptions view, Project project, double timelineTick, TitlePainter painterOrNull,
      ExportSettings style, double passed);

  /**
   * Returns the engine. Never null.
   */
  SceneFrame last();
  void release();
}
