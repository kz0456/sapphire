package dev.sui.config;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/**
 * The Resolution row in Video Settings on the Vulkan renderer's SDL window.
 * <ul>
 *   <li>Exclusive fullscreen (Borderless off): the monitor switches to that mode.</li>
 *   <li>Borderless: the monitor keeps its own mode. The window reports the chosen size to the game instead
 *       ({@code PylonDisplayMixin}), so the game, its menus and the mouse all work at that size, and the renderer stretches the
 *       picture over the screen. It looks like the same resolution in exclusive fullscreen.</li>
 * </ul>
 * A normal window is not affected. "Native" ({@link GlobalOptions#resolution} empty) is the monitor's own resolution.
 */
public final class Resolution {
  /**
   * The size the borderless window reports to the game, or 0 for its real size. Read by {@code PylonDisplayMixin}.
   */
  public static volatile int borderlessWidth, borderlessHeight;

  private static Object pylon;
  private static String appliedExclusive;
  private static Method isExclusive;
  private static boolean desktopFallback;
  private static Boolean wayland;

  /**
   * When the game was last in the background, or 0 once the window is right again.
   */
  private static long returned, checked;

  private Resolution() {}

  /**
   * Whether the resolution can be changed, which is once the window exists.
   */
  public static boolean supported() {
    return pylon() != null;
  }

  public static boolean desktopFallback() {
    return desktopFallback;
  }

  /**
   * Whether fullscreen can change the mode of the monitor. Wayland does not let games do that and would stretch the picture
   * instead, so fullscreen is borderless there.
   */
  static boolean exclusiveAvailable() {
    if (wayland == null) {
      try {
        wayland = "wayland".equals(Class.forName("org.lwjgl.sdl.SDLVideo").getMethod("SDL_GetCurrentVideoDriver").invoke(null));
      } catch (ReflectiveOperationException | LinkageError error) {
        wayland = false;
      }
    }
    return !wayland;
  }

  /**
   * Sets whether the window is fullscreen.
   *
   * <p>SDL can reject an exclusive mode and leave the window at its original size.
   */
  public static void setFullscreen(boolean enable) throws org.lwjgl.LWJGLException {
    // go from exclusive to borderless through a window, as the monitor has to be back in its own mode first
    if (enable && GlobalOptions.borderless && Display.isFullscreen() && pylon() != null && PylonFullscreen.exclusive(window()))
      Display.setFullscreen(false);
    Display.setFullscreen(enable);
    if (Display.isFullscreen()) return;
    desktopFallback = false;
    if (!enable || GlobalOptions.borderless) return;
    try {
      Object display = pylon();
      if (display == null || !Borderless.pylonExclusive(display, false)) return;
      Display.setFullscreen(true);
      desktopFallback = Display.isFullscreen();
    } catch (ReflectiveOperationException error) {
      dev.sui.Sui.reportOnce("fullscreen desktop mode", error);
    }
  }

  private static Object pylon() {
    if (pylon != null) return pylon;
    try {
      Class<?> c = Class.forName("pl.tomgirl.pylon.window.DisplaySdl");
      Object d = c.getMethod("instance").invoke(null);
      if (d == null || !(Boolean) c.getMethod("isCreated").invoke(d)) return null;
      pylon = d;
      return d;
    } catch (Throwable notReady) {
      return null;
    }
  }

  private static long window() {
    try {
      return (Long) pylon.getClass().getMethod("getHandle").invoke(pylon);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  /**
   * Returns "Native" followed by every size the monitor offers, largest first.
   */
  public static String[] choices() {
    List<String> out = new ArrayList<>();
    out.add("Native");
    try {
      DisplayMode[] modes = Display.getAvailableDisplayModes();
      List<int[]> sizes = new ArrayList<>();
      for (DisplayMode m : modes) {
        if (m.getWidth() < 640 || m.getHeight() < 480) continue;
        boolean seen = false;
        for (int[] s : sizes) if (s[0] == m.getWidth() && s[1] == m.getHeight()) { seen = true; break; }
        if (!seen) sizes.add(new int[] {m.getWidth(), m.getHeight()});
      }
      sizes.sort((a, b) -> a[0] != b[0] ? b[0] - a[0] : b[1] - a[1]);
      for (int[] s : sizes) out.add(s[0] + "x" + s[1]);
    } catch (Throwable ignored) {
      // there is no list of modes, so only offer Native
    }
    String saved = GlobalOptions.resolution;
    if (saved != null && !saved.isEmpty() && !out.contains(saved)) out.add(saved);
    return out.toArray(new String[0]);
  }

  /**
   * Returns the row's index for the saved setting.
   */
  public static int index(String[] choices) {
    String saved = GlobalOptions.resolution;
    if (saved == null || saved.isEmpty()) return 0;
    for (int i = 0; i < choices.length; i++) if (choices[i].equals(saved)) return i;
    return 0;
  }

  /**
   * Invoked when the row was changed.
   */
  public static void choose(String choice) {
    GlobalOptions.resolution = choice == null || "Native".equals(choice) ? "" : choice;
    frame();
  }

  private static int[] parse(String text) {
    if (text == null || text.isEmpty()) return null;
    int x = text.indexOf('x');
    if (x <= 0) return null;
    try {
      int w = Integer.parseInt(text.substring(0, x).trim()), h = Integer.parseInt(text.substring(x + 1).trim());
      return w >= 320 && h >= 240 ? new int[] {w, h} : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /**
   * Keeps the window and the game at the chosen resolution. Called every frame, and when the setting changes.
   */
  public static void frame() {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      Object display = pylon();
      if (mc == null || display == null) return;
      Class<?> c = display.getClass();
      if (isExclusive == null) isExclusive = c.getMethod("isExclusiveFullscreen");
      int[] size = parse(GlobalOptions.resolution);
      boolean exclusive = (Boolean) isExclusive.invoke(display);
      boolean fullscreen = mc.isFullScreen();
      if (exclusive && fullscreen) {
        long now = System.nanoTime();
        if (!Display.isActive()) {
          PylonFullscreen.background(window());
          returned = now;
        } else if (returned != 0 && now - checked > 100_000_000L) {
          // the monitor needs a moment to change its mode
          PylonFullscreen.foreground(window());
          checked = now;
          if (now - returned > 3_000_000_000L) returned = 0;
        }
      }

      // exclusive fullscreen uses the monitor's mode. pylon picks the highest refresh rate for that size.
      String wantExclusive = size == null ? "" : GlobalOptions.resolution;
      if (!wantExclusive.equals(appliedExclusive)) {
        Method setMode = c.getMethod("setFullscreenDisplayMode", DisplayMode.class);
        setMode.invoke(display, size == null ? null : new DisplayMode(size[0], size[1]));
        boolean modeDiffers = size == null ? appliedExclusive != null
            : Display.getWidth() != size[0] || Display.getHeight() != size[1];
        appliedExclusive = wantExclusive;
        if (exclusive && fullscreen && modeDiffers) {
          // apply the new mode on the same monitor and keep the saved geometry of the window
          setFullscreen(true);
        }
      }

      // borderless reports the chosen size to the game and the renderer stretches it over the screen. PylonDisplayMixin
      // checks for borderless fullscreen itself, so a switch to a normal window never sees the chosen size.
      borderlessWidth = size == null ? 0 : size[0];
      borderlessHeight = size == null ? 0 : size[1];

      // in fullscreen the game does not follow size changes by itself
      if (fullscreen) {
        int w = Display.getWidth(), h = Display.getHeight();
        if (w > 0 && h > 0 && (w != mc.displayWidth || h != mc.displayHeight))
          ((dev.sui.mixin.MinecraftResizeInvoker) mc).sui$resize(w, h);
      }
    } catch (Throwable ignored) {
      // the window is not ready, try again next frame
    }
  }
}
