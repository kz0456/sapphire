package dev.replay.render;

import dev.replay.adapter.RenderAdapter;
import dev.replay.adapter.SavedView;
import dev.replay.api.Clip;
import dev.replay.api.ExportSettings;
import dev.replay.api.Project;
import dev.replay.api.SceneFrame;
import dev.replay.api.TitlePainter;
import dev.replay.api.ViewOptions;
import dev.replay.play.PlayScene;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;

/**
 * Draws the picture of the preview with the motion blur and colors the video will have.
 */
public final class ScenePainterImpl implements ScenePainter {
  private static final int MAX = 4096;

  /**
   * The number of pictures of 1/60 s after which Phosphor's trail is no longer seen at the greatest strength.
   */
  private static final int TRAIL = 10;

  /**
   * The limits for how many pictures make up one of the preview, when standing still and while playing.
   */
  private static final int STILL_SAMPLES = 32, FIRST_SAMPLES = 8, LEAST_SAMPLES = 4;

  /**
   * The nanoseconds between two pictures of the preview above which it is not smooth, and below which there is room for
   * more samples.
   */
  private static final long SLOW = 21_000_000, FAST = 18_000_000, AGAIN = 4_000_000_000L;

  private final RenderAdapter adapter;
  private int askedWidth = 1280;
  private int askedHeight = 720;
  private Framebuffer target;
  private SceneFrame last = SceneFrame.NONE;
  private long serial;
  private final Grading grading;
  private Blend blend;

  private ExportSettings before;
  private boolean smeared;
  private long lastDrawn, tooMany;
  private int samples = FIRST_SAMPLES, most = Integer.MAX_VALUE;

  public ScenePainterImpl(RenderAdapter adapter) {
    this.adapter = adapter;
    grading = new Grading(adapter);
  }

  @Override
  public void size(int width, int height) {
    askedWidth = even(width);
    askedHeight = even(height);
  }

  private static int even(double size) {
    return Math.max(64, Math.min(MAX, (int) Math.round(size / 2) * 2));
  }

  /**
   * Returns the height the preview is drawn at.
   *
   * <p>A preview smaller than the recorded window is drawn as large as that and shown smaller, so that its HUD is as
   * recorded.
   */
  private int drawnHeight() {
    int recorded = ReplayState.active ? PlayScene.windowHeight : 0;
    if (recorded <= askedHeight) return askedHeight;
    int part = 1;
    for (int i = 2; i <= PlayScene.guiScale; i++)
      if (PlayScene.guiScale % i == 0 && recorded / i >= askedHeight) part = i;
    double height = (double) recorded / part;
    double width = height * askedWidth / askedHeight;
    int most = Math.min(MAX, adapter.maxSize());
    return width > most || height > most ? askedHeight : even(height);
  }

  @Override
  public SceneFrame draw(Moments moments, ViewOptions view, Project project, double timelineTick, TitlePainter painter,
      ExportSettings style, double passed) {
    int height = drawnHeight();
    int width = height == askedHeight ? askedWidth : even((double) height * askedWidth / askedHeight);
    if (target == null || target.framebufferWidth != width || target.framebufferHeight != height) {
      release();
      target = adapter.newTarget(width, height, true);
      passed = 0;
    }
    if (style == null || !style.equals(before)) passed = 0;
    before = style;
    ViewOptions shown = view == null ? ViewOptions.defaults() : view;
    SavedView saved = adapter.beginScene(target, Scene.guiScale(shown, height), shown);
    try {
      if (Minecraft.getMinecraft().theWorld == null) black(width, height);
      else {
        int clip = project == null ? -1 : project.clipIndexAt((int) Math.floor(timelineTick));
        if (style != null) grading.begin(style.grade);
        world(moments, style, clip < 0 ? null : project.clips.get(clip), passed);
        target.bindFramebuffer(true);
        if (moments.pose() == null || shown.hudInFreeCamera) adapter.renderOverlay(moments.partial());
        if (style != null) grading.finish(target, style.grade);
      }
      if (project != null) {
        int index = project.clipIndexAt((int) Math.floor(timelineTick));
        if (index >= 0)
          Decor.fade(target.framebufferObject, width, height, Decor.black(project, index, timelineTick));
        target.bindFramebuffer(true);
        Decor.titles(project, timelineTick, painter, width, height);
      }
      Pass.begin(target.framebufferObject, width, height);
      Pass.opaque();
      Pass.end();
    } finally {
      grading.stop();
      ReplayState.frameSeconds = 0;
      adapter.endScene(saved);
    }
    return last = new SceneFrame(target.framebufferTexture, width, height,
        (float) width / target.framebufferTextureWidth, (float) height / target.framebufferTextureHeight, ++serial);
  }

  private void render(Moments moments) {
    adapter.renderWorld(moments.partial(), moments.pose(), false);
  }

  /**
   * Draw the world with motion blur.
   *
   * <p>What lies before a single picture is drawn for it, so that it looks as it will in the video.
   */
  private void world(Moments moments, ExportSettings style, Clip clip, double passed) {
    long now = System.nanoTime(), took = now - lastDrawn;
    lastDrawn = now;
    if (style == null || !style.blur || clip == null || clip.skipBlur) {
      render(moments);
      return;
    }
    double frame = 1 / style.fps(), ticks = 20.0 * clip.speed.num / clip.speed.den;
    if (style.unity > 0) {
      for (int i = passed > 0 ? 0 : 2; i >= 0; i--) {
        moments.back(i * frame * ticks);
        ReplayState.frameSeconds = passed > 0 ? passed : frame;
        smeared = Foreign.unity(style.unity, false, passed <= 0 && i == 2);
        render(moments);
        if (smeared) Foreign.unityDone();
      }
      return;
    }
    if (blend == null) blend = new Blend(target);
    if (style.phosphor > 0) {
      if (passed > 0) {
        render(moments);
        blend.glow(Blend.keep(style.phosphor, took / 1e9, style.fps()));
        return;
      }
      for (int i = TRAIL; i >= 0; i--) {
        moments.back(i * frame * ticks);
        render(moments);
        blend.glow(i == TRAIL ? 0 : Blend.keep(style.phosphor, frame, style.fps()));
      }
      return;
    }
    boolean resamples = style.resample > 0;
    if (resamples ? !Blend.resamples() : !Blend.adds()) {
      render(moments);
      return;
    }
    int wanted = resamples ? style.drawn() : style.blurSamples;
    int count = Math.min(wanted, passed > 0 ? pace(now, took, wanted) : STILL_SAMPLES);
    double open = frame * ticks * style.open(), early = Math.max(0, open - frame * ticks);
    // the shutter opens at the moment as in the video, or before it if it stays open for several pictures. while
    // playing it closes there instead, as what comes next is not known yet
    boolean ahead = passed <= 0 && moments.partial() + open - early <= 1;
    for (int i = 0; i < count; i++) {
      moments.back(ahead ? early - open * i / count : open * (count - 1 - i) / count);
      render(moments);
      if (resamples) blend.add(i == 0);
      else blend.accumulate(i == 0, 1F / count);
    }
    moments.back(0);
    if (resamples) blend.average(count);
    else blend.resolve(1);
  }

  /**
   * Returns as many samples as leave the preview smooth.
   */
  private int pace(long now, long took, int wanted) {
    if (took > SLOW && samples > LEAST_SAMPLES) {
      most = samples - 1;
      tooMany = now;
      samples = Math.max(LEAST_SAMPLES, samples * 3 / 4);
    } else if (took < FAST && samples < wanted) {
      if (now - tooMany > AGAIN) most = Integer.MAX_VALUE;
      if (samples < most) samples++;
    }
    return samples;
  }

  private void black(int width, int height) {
    Pass.begin(target.framebufferObject, width, height);
    Pass.fill(0, 0, 0, 1);
    Pass.end();
  }

  @Override
  public SceneFrame last() {
    return last;
  }

  @Override
  public void release() {
    if (target != null) target.deleteFramebuffer();
    target = null;
    if (blend != null) blend.free();
    blend = null;
    grading.free();
    if (smeared) Foreign.unityOver();
    smeared = false;
    before = null;
    last = SceneFrame.NONE;
  }
}
