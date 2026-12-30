package dev.replay.render;

import dev.replay.adapter.RenderAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;

/**
 * Halves the picture of the window until it is small enough, and reads it a few pictures later.
 */
public final class PictureGrabberImpl implements PictureGrabber {
  /**
   * How many game loops the pixels have to arrive.
   *
   * <p>They are taken in the first loop that has them, so nothing waits.
   */
  private static final int LOOPS = 300;

  private final RenderAdapter adapter;
  private final Executor nextLoop;
  private final List<Framebuffer> steps = new ArrayList<>();
  private PixelReader reader;
  private boolean busy;

  public PictureGrabberImpl(RenderAdapter adapter, Executor nextLoop) {
    this.adapter = adapter;
    this.nextLoop = nextLoop;
  }

  @Override
  public boolean grab(int width, int height, Consumer<byte[]> pixels) {
    Framebuffer window = Minecraft.getMinecraft().getFramebuffer();
    if (busy || Scene.view != null || window == null || window.framebufferObject <= 0 || width < 1 || height < 1)
      return false;
    int texture = window.framebufferTexture;
    float right = (float) window.framebufferWidth / window.framebufferTextureWidth;
    float top = (float) window.framebufferHeight / window.framebufferTextureHeight;
    // use the middle of the picture if the shapes differ
    float wide = (float) window.framebufferWidth * height / ((float) window.framebufferHeight * width);
    float cutX = wide > 1 ? right * (1 - 1 / wide) / 2 : 0;
    float cutY = wide < 1 ? top * (1 - wide) / 2 : 0;
    int count = 1;
    while ((width << count) * 1.01F < window.framebufferWidth && count < 6) count++;
    prepare(width, height, count);
    for (int i = count - 1; i >= 0; i--) {
      Framebuffer step = steps.get(i);
      Pass.begin(step.framebufferObject, step.framebufferWidth, step.framebufferHeight);
      if (i == count - 1) Pass.picture(texture, cutX, top - cutY, right - cutX, cutY, 1);
      else Pass.picture(texture, 0, 0, 1, 1, 1);
      if (i == 0) Pass.opaque();
      Pass.end();
      texture = step.framebufferTexture;
    }
    reader.start(steps.get(0).framebufferObject);
    busy = true;
    wait(LOOPS, width * height * 4, pixels);
    return true;
  }

  private void wait(int loops, int bytes, Consumer<byte[]> pixels) {
    nextLoop.execute(() -> {
      if (loops > 1 && !reader.arrived()) {
        wait(loops - 1, bytes, pixels);
        return;
      }
      PixelReader.Slot slot = reader.finish();
      byte[] copy = slot.pixels == null ? null : new byte[bytes];
      if (copy != null) slot.pixels.get(copy);
      reader.giveBack(slot);
      busy = false;
      if (copy != null) pixels.accept(copy);
    });
  }

  private void prepare(int width, int height, int count) {
    Framebuffer small = steps.isEmpty() ? null : steps.get(0);
    if (small == null || small.framebufferWidth != width || small.framebufferHeight != height) {
      release();
      reader = new PixelReader(width, height, 1);
    }
    while (steps.size() < count)
      steps.add(adapter.newTarget(width << steps.size(), height << steps.size(), false));
  }

  private void release() {
    for (Framebuffer step : steps) step.deleteFramebuffer();
    steps.clear();
    if (reader != null) reader.free();
    reader = null;
  }
}
