package dev.sui.feature.rawinput;

import dev.sui.config.GlobalOptions;
import dev.sui.config.Resolution;
import dev.sui.feature.FeatureModule;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;

/**
 * Controls how the mouse moves the camera.
 *
 * <p>Sapphire's window (pylon, SDL3) turns the camera with SDL's relative mouse mode, which on Windows reads raw input on
 * its own thread with fractional movement. High polling rate mice (1000 to 8000 Hz) lose no movement and do not cost
 * frame rate, unlike the old LWJGL 2 mouse code.
 *
 * <p>When enabled, the mouse moves the camera exactly as the device reports it. When disabled, Windows' pointer speed and
 * "Enhance pointer precision" (mouse acceleration) are applied first, through SDL's relative system scale.
 */
public final class RawInputModule extends FeatureModule {
  private static volatile RawInputModule instance;

  /**
   * The mode SDL was last told to use, or null before the first frame. True is raw, and false uses the Windows pointer
   * settings.
   *
   * <p>Public for checks.
   */
  public static volatile Boolean applied;
  private static boolean unavailable;
  private static int scaledWidth, scaledHeight;
  private static long nextDesktopCheck;
  private static double scaleX = 1.0, scaleY = 1.0;

  public RawInputModule() {
    super("Raw Input", true);
    instance = this;
  }

  /**
   * Passes the setting to SDL when it changed. Called once per frame.
   */
  public static void sync() {
    if (unavailable) return;
    RawInputModule m = instance;
    // no server has a say in how the mouse moves
    boolean raw = m == null || m.userEnabled();
    if (applied == null || applied != raw) {
      if (!Display.isCreated()) return;
      if (!Resolution.supported()) {
        unavailable = true;
        return;
      }
      try {
        Class<?> hints = Class.forName("org.lwjgl.sdl.SDLHints");
        String name = (String) hints.getField("SDL_HINT_MOUSE_RELATIVE_SYSTEM_SCALE").get(null);
        if (!(Boolean) hints.getMethod("SDL_SetHint", CharSequence.class, CharSequence.class)
            .invoke(null, name, raw ? "0" : "1")) return;
        applied = raw;
        // mouse reports cannot be judged without it
        LogManager.getLogger("Sapphire").info("Raw Input is " + (raw ? "on" : "off") + PointerSettings.describe());
      } catch (ReflectiveOperationException | LinkageError notSdl) {
        unavailable = true;
        return;
      }
    }
    String resolution = GlobalOptions.resolution;
    if (raw || !GlobalOptions.borderless || resolution == null || resolution.isEmpty() || !Display.isFullscreen()) {
      scaleX = scaleY = 1.0;
      scaledWidth = scaledHeight = 0;
      return;
    }

    int width = Display.getWidth(), height = Display.getHeight();
    long now = System.nanoTime();
    if (width == scaledWidth && height == scaledHeight && now - nextDesktopCheck < 0) return;
    scaledWidth = width;
    scaledHeight = height;
    nextDesktopCheck = now + 1_000_000_000L;
    try {
      DisplayMode desktop = Display.getDesktopDisplayMode();
      scaleX = desktop == null ? 1.0 : scale(width, desktop.getWidth());
      scaleY = desktop == null ? 1.0 : scale(height, desktop.getHeight());
    } catch (RuntimeException desktopChanging) {
      // a display can disappear between reading the window size and its desktop mode.
      scaleX = scaleY = 1.0;
    }
  }

  /**
   * Returns the scale to convert motion to the active fullscreen resolution. SDL has already applied the OS pointer
   * settings to it.
   */
  static double scale(int size, int desktopSize) {
    return size > 0 && desktopSize > 0 ? (double) size / desktopSize : 1.0;
  }

  public static double scaleX() { return scaleX; }
  public static double scaleY() { return scaleY; }
}
