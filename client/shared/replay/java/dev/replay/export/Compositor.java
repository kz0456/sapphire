package dev.replay.export;

import dev.replay.adapter.RenderAdapter;
import dev.replay.api.SceneFrame;
import dev.replay.engine.PictureTexture;
import dev.replay.render.Blend;
import dev.replay.render.Grading;
import dev.replay.render.Pass;
import dev.replay.render.PixelReader;
import net.minecraft.client.shader.Framebuffer;

/**
 * The part of an export which runs on the graphics card: the picture, the sum for motion blur and reading it back.
 *
 * <p>Must be used from the client thread.
 */
final class Compositor {
  private static final int PREVIEW_HEIGHT = 540;

  private final RenderAdapter adapter;
  private final int width;
  private final int height;
  final Framebuffer scene;
  final Grading grading;
  PixelReader reader;

  /**
   * The finished picture at its final size. This is upside down, as videos need it.
   */
  private final Framebuffer out;
  private PictureTexture before;
  private Blend blend;
  private Framebuffer small;
  private SceneFrame preview = SceneFrame.NONE;

  Compositor(RenderAdapter adapter, int width, int height, int oversize) {
    this.adapter = adapter;
    this.width = width;
    this.height = height;
    scene = adapter.newTarget(width * oversize, height * oversize, true);
    out = adapter.newTarget(width, height, false);
    reader = newReader();
    grading = new Grading(adapter);
  }

  private PixelReader newReader() {
    return new PixelReader(width, height, (long) width * height > 4_000_000 ? 4 : 6);
  }

  void freshReader() {
    reader.free();
    reader = newReader();
  }

  /**
   * Prepare the motion blur.
   *
   * @param open The amount of pictures the shutter stays open for.
   * @return Whether the renderer supports this.
   */
  boolean prepareBlur(boolean phosphor, double open) {
    try {
      blend = new Blend(scene, phosphor ? 1 : open);
      return phosphor ? phosphorWorks() : Blend.adds() && blurWorks();
    } catch (RuntimeException | LinkageError e) {
      return false;
    }
  }

  /**
   * Prepare for resampling.
   *
   * <p>Known grays are blended here too. Black three times and white once is 64.
   *
   * @return Whether the renderer supports this.
   */
  boolean prepareResampling() {
    try {
      blend = new Blend(scene);
      if (!Blend.resamples()) return false;
      for (int i = 0; i < 4; i++) {
        fill(i == 1 ? 1 : 0);
        add(i == 0);
      }
      average(4);
      return Math.abs(grey() - 64) <= 1;
    } catch (RuntimeException | LinkageError e) {
      return false;
    }
  }

  /**
   * Whether the blur gives the right result.
   *
   * <p>The renderer does not report errors, so known grays are blended. Black three times and white once is 137 in sRGB.
   */
  private boolean blurWorks() {
    for (int i = 0; i < 4; i++) {
      fill(i == 1 ? 1 : 0);
      accumulate(i == 0, 0.25F);
    }
    resolve(1);
    return Math.abs(grey() - 137) <= 2;
  }

  private boolean phosphorWorks() {
    fill(1);
    glow(0);
    fill(0);
    glow(0.5F);
    return Math.abs(grey() - 128) <= 2;
  }

  /**
   * Returns the gray the scene is read back as.
   */
  private int grey() {
    finishPicture();
    reader.start(out.framebufferObject);
    PixelReader.Slot slot = reader.finish();
    int value = slot.pixels == null ? 0 : slot.pixels.get((height / 2 * width + width / 2) * 4) & 255;
    reader.giveBack(slot);
    return value;
  }

  /**
   * See {@link Blend#glow}.
   */
  void glow(float keep) {
    blend.glow(keep);
  }

  void fill(float grey) {
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    Pass.fill(grey, grey, grey, 1);
    Pass.end();
  }

  /**
   * Add the scene to the sum.
   */
  void accumulate(boolean first, float share) {
    blend.accumulate(first, share);
  }

  /**
   * See {@link Blend#resolve}.
   */
  void resolve(double open) {
    blend.resolve(open);
  }

  /**
   * See {@link Blend#add}.
   */
  void add(boolean first) {
    blend.add(first);
  }

  /**
   * See {@link Blend#average}.
   */
  void average(int count) {
    blend.average(count);
  }

  /**
   * Forget the previous picture, as the next one has nothing to do with it.
   */
  void cut() {
    if (blend != null) blend.cut();
  }

  /**
   * Draw a stored picture of the previous clip over the scene.
   */
  void mixIn(int[] argb, float opacity) {
    if (before == null) before = new PictureTexture(width, height);
    before.set(argb);
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    Pass.mix();
    Pass.picture(before.id(), 0, 1, 1, 0, opacity);
    Pass.end();
  }

  /**
   * Bring the scene to its final size and orientation.
   */
  void finishPicture() {
    Pass.begin(out.framebufferObject, width, height);
    Pass.picture(scene.framebufferTexture, 0, 1, 1, 0, 1);
    Pass.opaque();
    Pass.end();
  }

  /**
   * Start reading back the finished picture.
   */
  void read() {
    reader.start(out.framebufferObject);
  }

  void updatePreview() {
    if (small == null) {
      int h = Math.min(PREVIEW_HEIGHT, height);
      small = adapter.newTarget(Math.max(1, Math.round((float) width * h / height)), h, false);
    }
    Pass.begin(small.framebufferObject, small.framebufferWidth, small.framebufferHeight);
    Pass.picture(out.framebufferTexture, 0, 1, 1, 0, 1);
    Pass.end();
    preview = new SceneFrame(small.framebufferTexture, small.framebufferWidth, small.framebufferHeight, 1, 1,
        preview.serial + 1);
  }

  /**
   * Returns the engine. Never null.
   */
  SceneFrame preview() {
    return preview;
  }

  void free() {
    preview = SceneFrame.NONE;
    reader.free();
    scene.deleteFramebuffer();
    out.deleteFramebuffer();
    if (small != null) small.deleteFramebuffer();
    if (before != null) before.free();
    if (blend != null) blend.free();
    grading.free();
  }
}
