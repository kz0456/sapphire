package dev.replay.engine.fake;

import dev.replay.api.CameraPose;
import dev.replay.api.Project;
import dev.replay.api.SceneFrame;
import dev.replay.engine.PictureTexture;

/**
 * Turns a place on the timeline into a texture.
 *
 * <p>Drawn by the CPU, so it is at most 640 pixels wide.
 */
final class FakeScene {
  private static final int MAX_WIDTH = 640;

  private FakePicture picture;
  private PictureTexture texture;
  private int[] flipped;
  private int width = 640, height = 360;
  private long serial;
  private SceneFrame last = SceneFrame.NONE;

  /**
   * Set the size.
   *
   * @return Whether it changed.
   */
  boolean size(int wantedWidth, int wantedHeight) {
    int w = Math.max(64, Math.min(MAX_WIDTH, wantedWidth)) & ~1;
    int h = Math.max(64, Math.min(1138, (int) ((long) wantedHeight * w / Math.max(1, wantedWidth)))) & ~1;
    if (w == width && h == height) return false;
    width = w;
    height = h;
    return true;
  }

  SceneFrame draw(Project project, double time, CameraPose camera, String note) {
    if (project.clips.isEmpty()) return SceneFrame.NONE;
    if (texture == null || texture.width != width || texture.height != height) {
      release();
      picture = new FakePicture(width, height);
      texture = new PictureTexture(width, height);
      flipped = new int[width * height];
    }
    int clip = project.clipIndexAt((int) time);
    double tick = sourceTime(project, clip, time);
    int hundredths = (int) (time * 5);
    String text = String.format("%d:%02d.%02d", hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
    FakePicture.flip(picture.paint(project.clips.get(clip).source, tick, camera, text,
        "clip " + (clip + 1) + "  tick " + (int) tick + "  " + note), flipped, width, height);
    texture.set(flipped);
    last = new SceneFrame(texture.id(), width, height, 1, 1, ++serial);
    return last;
  }

  /**
   * Returns the time in source ticks, including the fraction.
   */
  static double sourceTime(Project project, int clipIndex, double time) {
    if (clipIndex < 0) return 0;
    dev.replay.api.Clip clip = project.clips.get(clipIndex);
    double offset = (time - project.clipStart(clipIndex)) * clip.speed.num / clip.speed.den;
    return clip.start + Math.max(0, Math.min(clip.end - clip.start - 0.001, offset));
  }

  SceneFrame last() {
    return last;
  }

  void release() {
    if (texture != null) texture.free();
    texture = null;
    last = SceneFrame.NONE;
  }
}
