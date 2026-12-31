package dev.replay.render;

import java.nio.ByteBuffer;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * Creates motion blur from several pictures of one scene, for the preview and for exports.
 *
 * <p>Must be called on the client thread.
 */
public final class Blend {
  /**
   * Adds pictures with the exact sRGB curve, so that a moving light is as bright as in a photo.
   */
  private static final Program ADD = new Program("uniform sampler2D picture; uniform float share;\n"
      + "void main() { vec3 c = texture2D(picture, gl_TexCoord[0].xy).rgb;\n"
      + "  vec3 light = mix(pow((c + 0.055) / 1.055, vec3(2.4)), c / 12.92, step(c, vec3(0.04045)));\n"
      + "  gl_FragColor = vec4(light * share, share); }");
  private static final Program SHOW = new Program("uniform sampler2D picture;\n"
      + "void main() { vec3 c = clamp(texture2D(picture, gl_TexCoord[0].xy).rgb, 0.0, 1.0);\n"
      + "  vec3 s = mix(1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, c * 12.92, step(c, vec3(0.0031308)));\n"
      + "  gl_FragColor = vec4(s, 1.0); }");

  private static final Program SHARE = new Program("uniform sampler2D picture; uniform float share;\n"
      + "void main() { gl_FragColor = texture2D(picture, gl_TexCoord[0].xy) * share; }");

  /**
   * Adds plain color values, as video editors do.
   *
   * <p>They are added as whole numbers around 0, which the sum stores exactly, so that what stands still keeps its color.
   */
  private static final Program ADD_PLAIN = new Program("uniform sampler2D picture;\n"
      + "void main() { gl_FragColor = vec4(floor(texture2D(picture, gl_TexCoord[0].xy).rgb * 255.0 + 0.5) - 128.0, 1.0); }");
  private static final Program SHOW_PLAIN = new Program("uniform sampler2D picture; uniform float share;\n"
      + "void main() { gl_FragColor = vec4((texture2D(picture, gl_TexCoord[0].xy).rgb * share + 128.0) / 255.0, 1.0); }");

  private final Framebuffer scene;

  /**
   * The sums of the last pictures of the video.
   *
   * <p>If there is more than one, the last place holds all of them together.
   */
  private final int[] sums, textures;
  private final int kept;
  private int now, filled;

  public Blend(Framebuffer scene) {
    this(scene, 1);
  }

  /**
   * Create a blend.
   *
   * @param open How many pictures of the video the shutter stays open for. See {@link #resolve}.
   */
  public Blend(Framebuffer scene, double open) {
    this.scene = scene;
    kept = Math.max(1, (int) Math.ceil(open - 0.001));
    sums = new int[kept == 1 ? 1 : kept + 1];
    textures = new int[sums.length];
    for (int i = 0; i < sums.length; i++) make(i);
  }

  private void make(int i) {
    int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
    int bound = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
    textures[i] = GL11.glGenTextures();
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[i]);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, scene.framebufferWidth, scene.framebufferHeight, 0,
        GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
    sums[i] = GL30.glGenFramebuffers();
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, sums[i]);
    GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, textures[i], 0);
    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
  }

  /**
   * Whether this renderer can add pictures. It only has {@link #glow} otherwise.
   */
  public static boolean adds() {
    return ADD.ready() && SHOW.ready() && SHARE.ready();
  }

  /**
   * Whether this renderer can resample.
   */
  public static boolean resamples() {
    return ADD_PLAIN.ready() && SHOW_PLAIN.ready();
  }

  /**
   * Returns how much of the last picture Phosphor keeps after this time in a video of {@code fps}, using the weights of
   * Motion Blur.
   *
   * <p>As in the game, the weights count per picture. They count for 60 FPS in a slower video, or the trails would last
   * too long.
   */
  public static float keep(int strength, double seconds, double fps) {
    return (float) Math.pow(Math.min(0.675, 0.095 * strength), Math.max(60, fps) * seconds);
  }

  /**
   * Forget the pictures so far, as nothing leads from them to the next one.
   */
  public void cut() {
    filled = 0;
  }

  /**
   * Draw the scene over what is left of the pictures before it, blended like the live Phosphor.
   *
   * @param keep The share that is left, where 0 starts over.
   */
  public void glow(float keep) {
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    Pass.opaque();
    Pass.end();
    Pass.begin(sums[0], scene.framebufferWidth, scene.framebufferHeight);
    if (keep > 0) Pass.mix();
    Pass.picture(scene.framebufferTexture, 0, 0, 1, 1, 1 - keep);
    Pass.end();
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    Pass.picture(textures[0], 0, 0, 1, 1, 1);
    Pass.end();
  }

  /**
   * Add the scene to the sum.
   *
   * @param first Whether a new picture of the video begins.
   */
  public void accumulate(boolean first, float share) {
    if (first) {
      now = (now + 1) % kept;
      filled = Math.min(kept, filled + 1);
    }
    Pass.begin(sums[now], scene.framebufferWidth, scene.framebufferHeight);
    try {
      if (first) Pass.fill(0, 0, 0, 0);
      Pass.add();
      ADD.use("picture");
      ADD.set("share", share);
      Pass.picture(scene.framebufferTexture, 0, 0, 1, 1, 1);
    } finally {
      Program.none();
      Pass.end();
    }
  }

  /**
   * Turn the sum into the scene.
   *
   * @param open How many sums count, where the oldest one counts with what is left. For example, 2.5 counts two and a
   *     half.
   */
  public void resolve(double open) {
    int picture = textures[now];
    if (filled > 1) {
      double all = Math.min(filled, open);
      Pass.begin(sums[kept], scene.framebufferWidth, scene.framebufferHeight);
      try {
        Pass.fill(0, 0, 0, 0);
        Pass.add();
        SHARE.use("picture");
        for (int i = 0; i < filled; i++) {
          SHARE.set("share", (float) (Math.min(1, all - i) / all));
          Pass.picture(textures[(now - i + kept) % kept], 0, 0, 1, 1, 1);
        }
      } finally {
        Program.none();
        Pass.end();
      }
      picture = textures[kept];
    }
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    try {
      SHOW.use("picture");
      Pass.picture(picture, 0, 0, 1, 1, 1);
    } finally {
      Program.none();
      Pass.end();
    }
  }

  /**
   * Add the scene to the plain sum.
   *
   * @param first Whether a new picture of the video begins.
   */
  public void add(boolean first) {
    Pass.begin(sums[0], scene.framebufferWidth, scene.framebufferHeight);
    try {
      if (first) Pass.fill(0, 0, 0, 0);
      Pass.add();
      ADD_PLAIN.use("picture");
      Pass.picture(scene.framebufferTexture, 0, 0, 1, 1, 1);
    } finally {
      Program.none();
      Pass.end();
    }
  }

  /**
   * Turn the plain sum into the scene.
   *
   * @param count How many pictures were added.
   */
  public void average(int count) {
    Pass.begin(scene.framebufferObject, scene.framebufferWidth, scene.framebufferHeight);
    try {
      SHOW_PLAIN.use("picture");
      SHOW_PLAIN.set("share", 1F / count);
      Pass.picture(textures[0], 0, 0, 1, 1, 1);
    } finally {
      Program.none();
      Pass.end();
    }
  }

  public void free() {
    for (int i = 0; i < sums.length; i++) {
      GL30.glDeleteFramebuffers(sums[i]);
      GL11.glDeleteTextures(textures[i]);
    }
  }
}
