package dev.sui.gui;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * Lets one of Sapphire's screens melt into the next instead of disappearing from one frame to the other.
 *
 * <p>The screen that is left calls {@link #left}. The one that follows takes the last picture in {@link #enter} and draws
 * it over itself with {@link #draw} while it fades. Screens that show the same panel also hand over where it was, so
 * that it moves to its new place.
 */
public final class ScreenFade {
  private static final float SECONDS = 0.2F;

  /**
   * The most that a single frame counts for, so a slow one does not skip the fade.
   */
  private static final long LONGEST = 35_000_000L;

  /**
   * The longest time between two screens for one to count as following the other.
   */
  private static final long TOGETHER = 100_000_000L;
  private static final int FRAMEBUFFER_BINDING = 0x8CA6;

  private static java.lang.ref.WeakReference<GuiScreen> shown = new java.lang.ref.WeakReference<>(null);
  private static boolean leaving, broken;
  private static long leftAt;

  /**
   * When the fade was last drawn, or 0 before it starts, and how much of it has passed.
   */
  private static long drawnAt, faded;
  private static float[] panel;

  /**
   * The slots for the picture of the last screen, the two of {@link #layer} and what is under the logo.
   */
  private static final int LAST = 0, CLEAN = 1, LIVE = 2, UNDER = 3, LAST_UNDER = 4;

  /**
   * The textures of the pictures.
   *
   * <p>These are reused, as a picture created right after another was deleted could still show the old content.
   */
  private static final int[] textures = new int[5], wides = new int[5], talls = new int[5];
  private static boolean showing, held, early, apart;

  /**
   * Where the pictures of what is under the logo belong, as x, y, width and height from the bottom left.
   */
  private static int[] under, lastUnder;

  /**
   * The part of the window that pictures are cut to, as its left, bottom, right and top edge from 0 to 1, or null.
   */
  private static float[] bounds;

  private ScreenFade() {}

  /**
   * Invoked from {@code onGuiClosed}.
   *
   * @param box The panel on screen as x, y, width and height in canvas units, or null.
   */
  public static void left(float[] box) {
    leaving = true;
    leftAt = System.nanoTime();
    panel = box;
  }

  /**
   * Invoked from {@code initGui}, which also runs when the window is resized.
   *
   * @return The panel of the previous screen if it had one and this screen has just replaced it, or null.
   */
  public static float[] enter(GuiScreen screen) {
    boolean follows = leaving && System.nanoTime() - leftAt < TOGETHER;
    if (!follows) {
      if (shown.get() != screen) drop();
      shown = new java.lang.ref.WeakReference<>(screen);
      return null;
    }
    leaving = false;
    shown = new java.lang.ref.WeakReference<>(screen);
    Minecraft mc = Minecraft.getMinecraft();
    if (held && showing && wides[LAST] == mc.displayWidth && talls[LAST] == mc.displayHeight) {
      // the held picture is complete, while the window may be in the middle of its next frame
      held = false;
    } else {
      drop();
      showing = last();
    }
    float[] box = panel;
    panel = null;
    return box;
  }

  /**
   * Melt what the screen showed until now into what it shows next.
   *
   * <p>Used for a click or key that has just changed it.
   */
  public static void melt(GuiScreen screen) {
    if (shown.get() != screen) return;
    drop();
    showing = last();
  }

  private static boolean last() {
    lastUnder = null;
    if (!take(LAST)) return false;
    if (under == null || !Emblem.shown()) return true;
    // the logo leaves this place on its own, so the picture needs what was under it
    lastUnder = under;
    under = null;
    for (int[] list : new int[][] {textures, wides, talls}) {
      int one = list[UNDER];
      list[UNDER] = list[LAST_UNDER];
      list[LAST_UNDER] = one;
    }
    return true;
  }

  /**
   * Say that the logo is not on screen.
   */
  static void nothingUnder() {
    under = null;
  }

  /**
   * Remember what is in a box before the logo is drawn over it.
   *
   * @param box The left, top, right and bottom edge in device pixels.
   */
  static void under(double[] box) {
    Minecraft mc = Minecraft.getMinecraft();
    int x = Math.max(0, (int) Math.floor(box[0])), y = Math.max(0, (int) Math.floor(box[1]));
    int w = Math.min(mc.displayWidth, (int) Math.ceil(box[2])) - x, h = Math.min(mc.displayHeight, (int) Math.ceil(box[3])) - y;
    nothingUnder();
    if (w <= 0 || h <= 0) return;
    int[] part = {x, mc.displayHeight - y - h, w, h};
    if (take(UNDER, part)) under = part;
  }

  /**
   * Draw the picture of the last screen now, so that what follows in this frame is in front of it.
   *
   * @return Whether what shows now could be kept for {@link #outside}.
   */
  public static boolean behindPanel(GuiScreen screen) {
    fade(screen);
    early = true;
    return take(CLEAN);
  }

  /**
   * Draw the last screen only where its panel was, on top of the empty panel that takes over from it.
   *
   * <p>What was on the old panel is gone before what is on the new one shows, as both at once look like a mistake.
   *
   * @param edges The left, top, right and bottom edge in device pixels.
   * @return The opacity of what is on the new panel.
   */
  public static float within(GuiScreen screen, double[] edges) {
    early = true;
    if (!showing || held || shown.get() != screen) return 1;
    float t = progress();
    if (t >= 1) {
      drop();
      return 1;
    }
    float w = wides[LAST], h = talls[LAST];
    bounds = new float[] {Math.round(edges[0]) / w, 1 - Math.round(edges[3]) / h, Math.round(edges[2]) / w, 1 - Math.round(edges[1]) / h};
    apart = Emblem.expected();
    over(LAST, 1 - smooth(t / 0.5F));
    bounds = null;
    return smooth((t - 0.3F) / 0.7F);
  }

  private static float progress() {
    long now = UiClock.nanos();
    if (drawnAt != 0) faded += Math.max(0, Math.min(LONGEST, now - drawnAt));
    drawnAt = now;
    return Math.min(1, faded / 1.0e9F / SECONDS);
  }

  private static float smooth(float t) {
    t = Math.max(0, Math.min(1, t));
    return t * t * (3 - 2 * t);
  }

  /**
   * Put back what {@link #behindPanel} saw everywhere outside a shape, which cuts what was drawn since to it.
   *
   * @param shape A shape without inward corners, as points in device pixels.
   */
  static void outside(double[][] shape) {
    double mx = 0, my = 0;
    for (double[] p : shape) {
      mx += p[0] / shape.length;
      my += p[1] / shape.length;
    }
    double cx = mx, cy = my, far = 4.0 * (wides[CLEAN] + talls[CLEAN]);
    draw(CLEAN, 1, () -> {
      for (int i = 0; i < shape.length; i++) {
        double[] a = shape[i], b = shape[(i + 1) % shape.length];
        double al = Math.max(1, Math.hypot(a[0] - cx, a[1] - cy)), bl = Math.max(1, Math.hypot(b[0] - cx, b[1] - cy));
        double ax = (a[0] - cx) / al, ay = (a[1] - cy) / al, bx = (b[0] - cx) / bl, by = (b[1] - cy) / bl;
        spot(CLEAN, a[0], a[1]);
        spot(CLEAN, b[0], b[1]);
        spot(CLEAN, b[0] + bx * far, b[1] + by * far);
        spot(CLEAN, a[0] + ax * far, a[1] + ay * far);
      }
    });
  }

  private static void spot(int slot, double x, double y) {
    corner((float) (x / wides[slot]), (float) (1 - y / talls[slot]));
  }

  /**
   * Keep what the screen shows now until the next one takes over.
   *
   * <p>Used for a screen that needs a few frames to close.
   * @return Whether this is possible.
   */
  public static boolean hold(GuiScreen screen) {
    melt(screen);
    return held = showing;
  }

  /**
   * Fade a whole layer with everything on it as one picture.
   *
   * @param before Draws what is there without the layer, on top of what the window shows.
   * @param after Draws what is there with it.
   * @return False if this is not possible, in which case nothing is drawn.
   */
  public static boolean layer(float in, Runnable before, Runnable after) {
    if (!take(CLEAN)) return false;
    before.run();
    boolean both = take(LIVE);
    over(CLEAN, 1);
    after.run();
    if (both) over(LIVE, 1 - in);
    return true;
  }

  /**
   * Invoked at the end of {@code drawScreen}.
   */
  public static void draw(GuiScreen screen) {
    if (!early) fade(screen);
    early = false;
    Emblem.finish(showing && held);
  }

  private static void fade(GuiScreen screen) {
    if (!showing || shown.get() != screen) return;
    apart = held && Emblem.shown() || Emblem.expected();
    if (held) {
      over(LAST, 1);
      return;
    }
    float t = progress();
    if (t >= 1) {
      drop();
      return;
    }
    over(LAST, 1 - smooth(t));
  }

  /**
   * Show the picture of the last screen for one more frame.
   *
   * <p>Used when the next screen only starts drawing in the frame after.
   */
  public static void stay() {
    apart = Emblem.shown();
    if (showing) over(LAST, 1);
    Emblem.finish(showing);
  }

  /**
   * Whether the picture of the last screen is still visible.
   */
  public static boolean running() {
    return showing;
  }

  private static void drop() {
    showing = held = false;
    drawnAt = faded = 0;
  }

  /**
   * Copy what the window shows.
   */
  private static boolean take(int slot) {
    return take(slot, null);
  }

  /**
   * Copy a part of what the window shows, as x, y, width and height from the bottom left, or all of it.
   */
  private static boolean take(int slot, int[] part) {
    if (broken) return false;
    try {
      Minecraft mc = Minecraft.getMinecraft();
      Framebuffer window = mc.getFramebuffer();
      if (window == null) return false;
      int w = window.framebufferWidth, h = window.framebufferHeight;
      // in the middle of a resize, the window holds nothing worth showing
      if (w <= 0 || h <= 0 || w != mc.displayWidth || h != mc.displayHeight) return false;
      int target = GL11.glGetInteger(FRAMEBUFFER_BINDING), bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      if (target != 0 && target != window.framebufferObject) return false;
      if (target == 0) window.bindFramebuffer(false);
      try {
        if (part == null) opaque();
        else solid(part, w, h);
        if (textures[slot] == 0) textures[slot] = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[slot]);
        int left = part == null ? 0 : part[0], bottom = part == null ? 0 : part[1], wide = part == null ? w : part[2], tall = part == null ? h : part[3];
        // a part changes its size with every frame, so its texture only grows
        if (part == null ? w != wides[slot] || h != talls[slot] : wide > wides[slot] || tall > talls[slot]) {
          wides[slot] = part == null ? w : Math.max(wides[slot], (wide + 63) / 64 * 64);
          talls[slot] = part == null ? h : Math.max(talls[slot], (tall + 63) / 64 * 64);
          GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, wides[slot], talls[slot], 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE,
              (ByteBuffer) null);
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, left, bottom, wide, tall);
        return true;
      } finally {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        if (target == 0) window.unbindFramebuffer();
      }
    } catch (Throwable error) {
      fail(error);
      return false;
    }
  }

  /**
   * Make the window solid, as its opacity is left over from blending and would leave holes in the picture.
   */
  private static void opaque() {
    GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_SCISSOR_BIT);
    GL11.glDisable(GL11.GL_SCISSOR_TEST);
    GL11.glColorMask(false, false, false, true);
    GL11.glClearColor(0, 0, 0, 1);
    GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
    GL11.glPopAttrib();
  }

  /**
   * Make a part of the window solid, which a clear cannot do as the clip box would not be restored.
   */
  private static void solid(int[] part, float w, float h) {
    float x0 = part[0] / w, y0 = part[1] / h, x1 = (part[0] + part[2]) / w, y1 = (part[1] + part[3]) / h;
    plain(() -> {
      GL11.glDisable(GL11.GL_BLEND);
      GL11.glDisable(GL11.GL_TEXTURE_2D);
      GL11.glColorMask(false, false, false, true);
      GL11.glColor4f(0, 0, 0, 1);
      GL11.glBegin(GL11.GL_QUADS);
      box(x0, y0, x1, y1, 0, 0, 1, 1);
      GL11.glEnd();
    });
  }

  /**
   * Draw a picture over the whole window, without the logo if that is drawn by itself.
   */
  private static void over(int slot, float opacity) {
    int[] hole = slot == LAST && apart ? lastUnder : null;
    if (hole == null) {
      draw(slot, opacity, () -> box(0, 0, 1, 1, 0, 0, 1, 1));
      return;
    }
    float w = wides[LAST], h = talls[LAST], x0 = hole[0] / w, y0 = hole[1] / h, x1 = (hole[0] + hole[2]) / w, y1 = (hole[1] + hole[3]) / h;
    draw(LAST, opacity, () -> {
      box(0, 0, 1, y0, 0, 0, 1, y0);
      box(0, y1, 1, 1, 0, y1, 1, 1);
      box(0, y0, x0, y1, 0, y0, x0, y1);
      box(x1, y0, 1, y1, x1, y0, 1, y1);
    });
    draw(LAST_UNDER, opacity, () -> box(x0, y0, x1, y1, 0, 0, hole[2] / (float) wides[LAST_UNDER], hole[3] / (float) talls[LAST_UNDER]));
  }

  private static void box(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
    if (bounds != null) {
      float w = (u1 - u0) / (x1 - x0), h = (v1 - v0) / (y1 - y0), l = Math.max(x0, bounds[0]), b = Math.max(y0, bounds[1]);
      float r = Math.min(x1, bounds[2]), t = Math.min(y1, bounds[3]);
      if (r <= l || t <= b) return;
      u1 = u0 + (r - x0) * w;
      v1 = v0 + (t - y0) * h;
      u0 += (l - x0) * w;
      v0 += (b - y0) * h;
      x0 = l;
      y0 = b;
      x1 = r;
      y1 = t;
    }
    float[][] corners = {{x0, y0, u0, v0}, {x1, y0, u1, v0}, {x1, y1, u1, v1}, {x0, y1, u0, v1}};
    for (float[] c : corners) {
      GL11.glTexCoord2f(c[2], c[3]);
      GL11.glVertex2f(c[0] * 2 - 1, c[1] * 2 - 1);
    }
  }

  /**
   * Draw parts of a picture.
   */
  private static void draw(int slot, float opacity, Runnable quads) {
    plain(() -> {
      GL11.glEnable(GL11.GL_BLEND);
      GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
      GL11.glEnable(GL11.GL_TEXTURE_2D);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[slot]);
      GL11.glColor4f(1, 1, 1, opacity);
      GL11.glBegin(GL11.GL_QUADS);
      quads.run();
      GL11.glEnd();
    });
  }

  /**
   * Draw over the window, where the corners are at -1 and 1.
   *
   * <p>This is plain OpenGL that restores every state, so the game's own record stays right.
   */
  private static void plain(Runnable quads) {
    try {
      GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TEXTURE_BIT
          | GL11.GL_CURRENT_BIT | GL11.GL_TRANSFORM_BIT);
      GL11.glMatrixMode(GL11.GL_PROJECTION);
      GL11.glPushMatrix();
      GL11.glLoadIdentity();
      GL11.glMatrixMode(GL11.GL_MODELVIEW);
      GL11.glPushMatrix();
      GL11.glLoadIdentity();
      try {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        quads.run();
      } finally {
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        // the Vulkan translation does not restore this with the rest
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
      }
    } catch (Throwable error) {
      fail(error);
    }
  }

  private static void corner(float u, float v) {
    GL11.glTexCoord2f(u, v);
    GL11.glVertex2f(u * 2 - 1, v * 2 - 1);
  }

  private static void fail(Throwable error) {
    broken = true;
    drop();
    dev.sui.Sui.reportOnce("screen change", error);
  }
}
