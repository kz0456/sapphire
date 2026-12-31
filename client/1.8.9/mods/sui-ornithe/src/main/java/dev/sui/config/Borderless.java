package dev.sui.config;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;

/**
 * Borderless fullscreen, which is the "fullscreen desktop" mode of SDL.
 *
 * <p>Pylon uses it for the game's fullscreen unless its exclusive mode is on. F11 switches between it and a normal
 * window. With the setting off, F11 is exclusive fullscreen as in vanilla.
 */
public final class Borderless {
  /**
   * Whether this class put the game into fullscreen.
   */
  private static boolean applied;
  private static boolean want;

  /**
   * Whether borderless was just switched on and still has to take effect.
   */
  private static boolean pendingEnable;
  private static long lastToggle;

  private static Object pylonDisplay;
  private static Method pylonSetExclusive, pylonIsExclusive;
  private static Boolean pylonExclusive;

  private Borderless() {}

  /**
   * Returns Pylon's window, or null if it does not exist yet.
   */
  private static Object pylon() {
    if (pylonDisplay != null) return pylonDisplay;
    try {
      Class<?> c = Class.forName("pl.tomgirl.pylon.window.DisplaySdl");
      Object d = c.getMethod("instance").invoke(null);
      if (d == null || !(Boolean) c.getMethod("isCreated").invoke(d)) return null;
      pylonSetExclusive = c.getMethod("setExclusiveFullscreen", boolean.class);
      pylonIsExclusive = c.getMethod("isExclusiveFullscreen");
      pylonDisplay = d;
      return d;
    } catch (Throwable notReady) {
      return null;
    }
  }

  static boolean pylonExclusive(Object display, boolean exclusive) throws ReflectiveOperationException {
    if (pylonExclusive == null) pylonExclusive = (Boolean) pylonIsExclusive.invoke(display);
    if (pylonExclusive == exclusive) return false;
    pylonSetExclusive.invoke(display, exclusive);
    pylonExclusive = exclusive;
    return true;
  }

  private static void pylonSync(Object display, Minecraft mc) throws Exception {
    // Minecraft cannot toggle fullscreen until its framebuffer exists.
    if (want && pendingEnable && mc.getFramebuffer() == null) return;
    boolean changed = pylonExclusive(display, !want && Resolution.exclusiveAvailable() && !Resolution.desktopFallback());
    if (want && pendingEnable) {
      long now = System.currentTimeMillis();
      if (now - lastToggle < 1000) return;
      lastToggle = now;
      if (!mc.isFullScreen()) mc.toggleFullscreen();
      else if (changed || !Display.isFullscreen()) Resolution.setFullscreen(true);
      applied = Display.isFullscreen();
      pendingEnable = !applied;
    } else if (!want && applied) {
      applied = false;
      // leave the borderless fullscreen this class entered, so the next F11 is exclusive again
      if (mc.isFullScreen()) mc.toggleFullscreen();
    } else if (changed && mc.isFullScreen()) {
      // the native fullscreen mode may have been chosen before the saved setting was read
      Resolution.setFullscreen(true);
    }
  }

  /**
   * Invoked when the borderless setting changed, also by the saved setting at startup.
   */
  public static void apply(boolean on) {
    want = on;
    pendingEnable = on;
    lastToggle = 0;
    sync();
  }

  /**
   * Invoked once per frame.
   */
  public static void tick() {
    sync();
  }

  private static void sync() {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc == null) return;
      Object display = pylon();
      if (display != null) pylonSync(display, mc);
    } catch (Throwable ignored) {
      // the window is not ready, try again next frame
    }
  }
}
