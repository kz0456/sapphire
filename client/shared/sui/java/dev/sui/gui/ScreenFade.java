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
   * The longest time between two screens for one to count as following the other.
   */
  private static final long TOGETHER = 100_000_000L;
  private static final int FRAMEBUFFER_BINDING = 0x8CA6;

  private static java.lang.ref.WeakReference<GuiScreen> shown = new java.lang.ref.WeakReference<>(null);
  private static boolean leaving, broken;
  private static long leftAt, startedAt;
  private static float[] panel;

  /**
   * The slots for the picture of the last screen and the two of {@link #layer}.
   */
  private static final int LAST = 0, CLEAN = 1, LIVE = 2;

  /**
   * The textures of the pictures.
   *
   * <p>These are reused, as a picture created right after another was deleted could still show the old content.
   */
  private static final int[] textures = new int[3], wides = new int[3], talls = new int[3];
  private static boolean showing, held;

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
    drop();
    showing = take(LAST);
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
    showing = take(LAST);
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
    if (!showing || shown.get() != screen) return;
    if (held) {
      over(LAST, 1);
      return;
    }
    long now = UiClock.nanos();
    if (startedAt == 0) startedAt = now;
    float t = Math.max(0, Math.min(1, (now - startedAt) / 1.0e9F / SECONDS));
    if (t >= 1) {
      drop();
      return;
    }
    over(LAST, 1 - t * t * (3 - 2 * t));
  }

  /**
   * Show the picture of the last screen for one more frame.
   *
   * <p>Used when the next screen only starts drawing in the frame after.
   */
  public static void stay() {
    if (showing) over(LAST, 1);
  }

  /**
   * Whether the picture of the last screen is still visible.
   */
  public static boolean running() {
    return showing;
  }

  private static void drop() {
    showing = held = false;
    startedAt = 0;
  }

  /**
   * Copy what the window shows.
   */
  private static boolean take(int slot) {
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
        // the opacity of the window is left over from blending and would leave holes in the picture
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_SCISSOR_BIT);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glColorMask(false, false, false, true);
        GL11.glClearColor(0, 0, 0, 1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glPopAttrib();
        if (textures[slot] == 0) textures[slot] = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[slot]);
        if (w != wides[slot] || h != talls[slot])
          GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, w, h, 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        wides[slot] = w;
        talls[slot] = h;
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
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
   * Draw a picture over the whole window.
   *
   * <p>This is plain OpenGL that restores every state, so the game's own record stays right.
   */
  private static void over(int slot, float opacity) {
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
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[slot]);
        GL11.glColor4f(1, 1, 1, opacity);
        GL11.glBegin(GL11.GL_QUADS);
        corner(0, 0);
        corner(1, 0);
        corner(1, 1);
        corner(0, 1);
        GL11.glEnd();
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
