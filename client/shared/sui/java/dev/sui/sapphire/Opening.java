package dev.sui.sapphire;

import dev.sui.config.Borderless;
import dev.sui.config.FpsContexts;
import dev.sui.config.GlobalOptions;
import dev.sui.config.Resolution;
import dev.sui.gui.UiClock;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * The opening of the game, from the dark screen with the logo that covers the loading to the title screen.
 *
 * <p>The cover stays until the title screen draws its frames on time underneath, so nothing it loads late can be seen.
 * Everything moves with a clock that does not skip ahead when a frame takes long.
 */
public final class Opening {
  /**
   * The frames that have to be on time in a row, and how many to wait for that on a slow PC.
   */
  private static final int STEADY = 4, PATIENCE = 30;

  /**
   * How many seconds the cover takes to fade, when the first row of buttons follows and how long it all takes.
   */
  private static final double FADE = 0.5, FIRST = 0.16, NEXT = 0.045, END = 1.5;
  private static final long LONGEST = 50_000_000L;

  private static boolean shown;
  private static int texture, frames, steady;
  private static long last;

  /**
   * The seconds since the cover started to fade, or -1 while it is still up.
   */
  private static double since = -1;

  private Opening() {}

  /**
   * Show the cover. Invoked when the window exists and before the game loads its resources.
   */
  public static void show() {
    Minecraft mc = Minecraft.getMinecraft();
    try {
      // the game would only do this once everything is loaded, which changes the picture in the middle of the opening
      Borderless.apply(GlobalOptions.borderless);
      if (mc.gameSettings.fullScreen && !mc.isFullScreen()) mc.toggleFullscreen();
      Resolution.frame();
      int w = mc.displayWidth, h = mc.displayHeight;
      BufferedImage logo;
      try (InputStream in = Opening.class.getResourceAsStream("/assets/sapphire/ui/logo.png")) {
        logo = Images.fit(ImageIO.read(in), side());
      }
      Framebuffer window = mc.getFramebuffer();
      window.bindFramebuffer(true);
      GL11.glMatrixMode(GL11.GL_PROJECTION);
      GL11.glLoadIdentity();
      GL11.glOrtho(0, w, h, 0, -1, 1);
      GL11.glMatrixMode(GL11.GL_MODELVIEW);
      GL11.glLoadIdentity();
      GL11.glDisable(GL11.GL_DEPTH_TEST);
      cover(w, h, 1);
      texture = GL11.glGenTextures();
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
      GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, logo.getWidth(), logo.getHeight(), 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, bytes(logo));
      Gfx.texturedQuad(x() - side() / 2, y() - side() / 2, side(), side(), 0, 0, 1, 1, -1);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
      window.unbindFramebuffer();
      window.framebufferRender(w, h);
      Display.update();
      shown = true;
    } catch (Exception | LinkageError error) {
      dev.sui.Sui.reportOnce("opening", error);
    }
  }

  private static ByteBuffer bytes(BufferedImage image) {
    int w = image.getWidth(), h = image.getHeight();
    ByteBuffer out = BufferUtils.createByteBuffer(4 * w * h);
    // these buffers have the byte order of the PC
    out.order(java.nio.ByteOrder.BIG_ENDIAN);
    for (int argb : image.getRGB(0, 0, w, h, null, 0, w)) out.putInt(argb << 8 | argb >>> 24);
    out.flip();
    return out;
  }

  /**
   * Whether the cover took the place of the game's own.
   */
  public static boolean shown() {
    return shown;
  }

  /**
   * Draw the cover without the logo.
   */
  static void cover(float w, float h, float opacity) {
    if (opacity <= 0) return;
    Soft.rect(0, 0, w, h, Math.round(255 * opacity) << 24 | Theme.INK);
    Prism.draw(0, 0, w, h, opacity);
  }

  /**
   * Returns the middle and the side of the logo on the cover in device pixels.
   */
  static int x() {
    return Minecraft.getMinecraft().displayWidth / 2;
  }

  static int y() {
    return Minecraft.getMinecraft().displayHeight / 2 - Math.round(22 * unit());
  }

  static int side() {
    return 2 * Math.round(52 * unit());
  }

  private static float unit() {
    Minecraft mc = Minecraft.getMinecraft();
    return Math.max(1, Math.min(mc.displayWidth / 640F, mc.displayHeight / 360F));
  }

  /**
   * Invoked by the title screen in every frame.
   */
  static void frame() {
    if (since > END) return;
    long now = UiClock.nanos(), took = now - last;
    last = now;
    if (since >= 0) {
      since += Math.min(took, LONGEST) / 1.0e9;
      return;
    }
    // the renderer may still have needed it for the picture before
    if (frames == 1) GL11.glDeleteTextures(texture);
    steady = frames++ > 0 && took * FpsContexts.menu(Minecraft.getMinecraft()) < 1_500_000_000L ? steady + 1 : 0;
    if (steady >= STEADY || frames > PATIENCE) since = 0;
  }

  /**
   * Skip what is left of it. Invoked when the title screen closes, or when the game opens with another screen.
   */
  public static void end() {
    since = END + 1;
  }

  /**
   * Whether it is on screen, which has to be smooth even if another window has the focus.
   */
  public static boolean running() {
    return frames > 0 && since < END && UiClock.nanos() - last < 1_000_000_000L;
  }

  /**
   * Whether the cover is still up.
   */
  static boolean covered() {
    return since < 0;
  }

  static float cover() {
    return 1 - Theme.ease((float) (since / FADE));
  }

  /**
   * Returns the opacity of a row of the title screen.
   */
  static float in(int row) {
    return Theme.ease((float) ((since - FIRST - NEXT * row) / 0.24));
  }

  /**
   * Returns how far a row still is from its place, from 1 to 0 and slightly past it.
   */
  static float away(int row) {
    if (since > END) return 0;
    return 1 + (float) new Spring(0, 14, 0.66).from(0, 0, 0).to(-1, 0).at(since - FIRST - NEXT * row);
  }
}
