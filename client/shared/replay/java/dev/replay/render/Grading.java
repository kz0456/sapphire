package dev.replay.render;

import dev.replay.adapter.RenderAdapter;
import dev.replay.api.Grade;
import dev.replay.engine.EngineImpl;
import dev.sui.feature.colorgrading.ColorGradingModule;
import net.minecraft.client.shader.Framebuffer;

/**
 * Applies Color Grading to a drawn picture, for the preview and for exports.
 *
 * <p>It is calculated in the same way as the renderer does for the window. While something keeps its own colors, the draws
 * paint the graded ones by themselves and only the gamma is left for the end.
 */
public final class Grading {
  private static final Program PROGRAM = new Program("uniform sampler2D picture; uniform vec4 red; uniform vec4 green;\n"
      + "uniform vec4 blue; uniform float power;\n"
      + "void main() { vec4 c = vec4(texture2D(picture, gl_TexCoord[0].xy).rgb, 1.0);\n"
      + "  vec3 g = clamp(vec3(dot(red, c), dot(green, c), dot(blue, c)), 0.0, 1.0);\n"
      + "  gl_FragColor = vec4(pow(g, vec3(power)), 1.0); }");
  private static final float[] SAME = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
  private static boolean told;

  private final RenderAdapter adapter;
  private Framebuffer spare;
  private boolean painting;

  public Grading(RenderAdapter adapter) {
    this.adapter = adapter;
  }

  /**
   * Begin grading when the scene is bound and its world is drawn next.
   *
   * @param grade The settings, or null to do nothing.
   */
  public void begin(Grade grade) {
    stop();
    if (grade == null || grade.neutral() || !grade.keepNametags && !grade.keepHurt) return;
    int[] v = grade.sliders();
    painting = Foreign.paint(new int[] {v[0], v[1], v[2], v[3], v[4], v[5], (grade.keepNametags ? 1 : 0) + (grade.keepHurt ? 2 : 0)});
  }

  /**
   * Draw what follows in plain colors.
   *
   * <p>This is always called, no matter what went wrong.
   */
  public void stop() {
    if (painting) Foreign.unpaint();
    painting = false;
  }

  /**
   * Grade the world and HUD once they are drawn.
   */
  public void finish(Framebuffer scene, Grade grade) {
    boolean painted = painting;
    stop();
    if (grade == null || grade.neutral() || painted && grade.gamma == 100) return;
    if (!PROGRAM.ready()) {
      if (!told) EngineImpl.LOG.warn("This renderer cannot grade the colors of a clip");
      told = true;
      return;
    }
    int width = scene.framebufferWidth, height = scene.framebufferHeight;
    if (spare == null || spare.framebufferWidth != width || spare.framebufferHeight != height) {
      free();
      spare = adapter.newTarget(width, height, false);
    }
    float[] m = painted ? SAME : ColorGradingModule.matrix(grade.sliders());
    Pass.begin(spare.framebufferObject, width, height);
    try {
      PROGRAM.use("picture");
      PROGRAM.set("red", m[0], m[1], m[2], m[3]);
      PROGRAM.set("green", m[4], m[5], m[6], m[7]);
      PROGRAM.set("blue", m[8], m[9], m[10], m[11]);
      PROGRAM.set("power", 100F / grade.gamma);
      Pass.picture(scene.framebufferTexture, 0, 0, 1, 1, 1);
    } finally {
      Program.none();
      Pass.end();
    }
    Pass.begin(scene.framebufferObject, width, height);
    Pass.picture(spare.framebufferTexture, 0, 0, 1, 1, 1);
    Pass.end();
    scene.bindFramebuffer(true);
  }

  public void free() {
    if (spare != null) spare.deleteFramebuffer();
    spare = null;
  }
}
