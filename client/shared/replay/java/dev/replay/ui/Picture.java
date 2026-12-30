package dev.replay.ui;

import dev.replay.api.PlayerSession;
import dev.replay.api.Project;
import dev.replay.api.SceneFrame;
import dev.replay.api.Title;
import dev.replay.engine.ReplayMod;
import dev.replay.ui.kit.Ui;
import dev.replay.ui.kit.Native;
import net.minecraft.client.Minecraft;

/**
 * Draws the picture of the replay on a screen.
 */
final class Picture {
  private Picture() {}

  /**
   * Returns the left, top, width and height of the largest picture of a shape inside an area, on whole pixels.
   */
  static float[] fit(Ui ui, float shape, float x, float y, float w, float h) {
    float pw = Math.min(w, h * shape), ph = pw / shape;
    pw = Math.max(ui.px * 2, ui.snap(pw));
    ph = Math.max(ui.px * 2, ui.snap(ph));
    return new float[] {ui.snap(x + (w - pw) / 2), ui.snap(y + (h - ph) / 2), pw, ph};
  }

  static void draw(Ui ui, SceneFrame frame, float[] at, float r, int tint) {
    if (frame.texture != 0) ui.image(frame.texture, at[0], at[1], at[2], at[3], r, 0, frame.v, frame.u, 0, tint);
  }

  static void session(Ui ui, PlayerSession session, float[] at, float r) {
    session.frameSize(Math.max(2, Math.round(at[2] / ui.px)), Math.max(2, Math.round(at[3] / ui.px)));
    SceneFrame frame = session.frame();
    draw(ui, frame, at, r, -1);
    // the fake engine leaves titles to the screens
    if (ReplayMod.fake && frame.texture != 0) titles(ui, session.project(), session.time(), at);
  }

  private static void titles(Ui ui, Project project, double time, float[] at) {
    if (project.titles.isEmpty()) return;
    ui.clip(at[0], at[1], at[2], at[3]);
    Native.place(at[0] * ui.k, at[1] * ui.k, ui.px * ui.k);
    for (Title title : project.titles) {
      float shown = title.opacity(time);
      if (shown > 0) Titles.PAINTER.paint(title, Math.round(at[2] / ui.px), Math.round(at[3] / ui.px), shown * ui.fade);
    }
    Native.back();
    ui.unclip();
  }

  /**
   * Returns the shape of the game's window, for a file whose own size is unknown.
   */
  static float window() {
    Minecraft mc = Minecraft.getMinecraft();
    return Math.max(0.4F, Math.min(3, mc.displayWidth / (float) Math.max(1, mc.displayHeight)));
  }
}
