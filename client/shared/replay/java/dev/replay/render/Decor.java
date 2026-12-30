package dev.replay.render;

import dev.replay.api.Clip;
import dev.replay.api.Project;
import dev.replay.api.Title;
import dev.replay.api.TitlePainter;
import dev.replay.v.TitleView;

/**
 * Draws fades and titles over a picture, for the preview and for exports.
 *
 * <p>Must be called on the client thread.
 */
public final class Decor {
  private Decor() {}

  /**
   * Returns how black a clip is at a timeline tick, from 0 to 1.
   */
  public static float black(Project project, int index, double tick) {
    Clip clip = project.clips.get(index);
    double at = tick - project.clipStart(index);
    double left = clip.duration() - at;
    double light = 1;
    if (clip.fadeIn > 0) light = Math.min(light, at / clip.fadeIn);
    if (clip.fadeOut > 0) light = Math.min(light, left / clip.fadeOut);
    return (float) (1 - Math.max(0, light));
  }

  public static void fade(int framebuffer, int width, int height, float black) {
    if (black <= 0) return;
    Pass.begin(framebuffer, width, height);
    try {
      Pass.mix();
      Pass.fill(0, 0, 0, Math.min(1, black));
    } finally {
      Pass.end();
    }
  }

  /**
   * Draw the titles into the bound framebuffer.
   */
  public static void titles(Project project, double tick, TitlePainter painter, int width, int height) {
    if (painter == null) return;
    boolean open = false;
    try {
      for (Title title : project.titles) {
        if (tick < title.start || tick >= title.end || title.text.isEmpty()) continue;
        if (!open) TitleView.begin(width, height);
        open = true;
        // 0 is drawn too, as the editor shows the title being changed
        painter.paint(title, width, height, title.opacity(tick));
      }
    } finally {
      if (open) TitleView.end();
    }
  }
}
