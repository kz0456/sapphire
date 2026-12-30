package dev.sui.config;

import java.awt.Rectangle;
import java.lang.reflect.Method;
import java.nio.IntBuffer;
import java.util.function.Supplier;

/**
 * Synchronizes SDL fullscreen on Pylon's window thread.
 */
public final class PylonFullscreen {
  private static final long SDL_WINDOW_FULLSCREEN = 0x1L, SDL_WINDOW_HIDDEN = 0x8L;
  private static final long SDL_WINDOW_MINIMIZED = 0x40L, SDL_WINDOW_MAXIMIZED = 0x80L;
  private static Method call, sync, flags, windowSize, pixelSize, windowPosition, setSize, setPosition;
  private static Method fullscreenMode;

  private PylonFullscreen() {}

  public static final class Placement {
    private final WindowsFullscreen.Placement windows;
    private final Rectangle bounds;

    private Placement(WindowsFullscreen.Placement windows, Rectangle bounds) {
      this.windows = windows;
      this.bounds = bounds;
    }
  }

  public static Placement capturePlacement(long window) {
    return onWindowThread(() -> {
      invoke(sync, window);
      long state = invoke(flags, window);
      if ((state & (SDL_WINDOW_FULLSCREEN | SDL_WINDOW_HIDDEN | SDL_WINDOW_MINIMIZED)) != 0) return null;
      WindowsFullscreen.Placement windows = WindowsFullscreen.capture(WindowsFullscreen.sdlHandle(window));
      Rectangle bounds = (state & SDL_WINDOW_MAXIMIZED) == 0 ? windowBounds(window) : null;
      return windows == null && bounds == null ? null : new Placement(windows, bounds);
    });
  }

  /**
   * Puts the monitor back in its own mode before exclusive fullscreen ends.
   *
   * <p>SDL can lose track of the mode it set and then never puts it back. After 1280x720 the whole screen stayed at
   * 1280x720, in borderless and in a window, even with the resolution back on Native.
   */
  public static void leaveExclusive(long window) {
    onWindowThread(() -> {
      if (!exclusiveNow(window)) return null;
      WindowsFullscreen.restoreMonitor(true);
      invoke(sync, window);
      return null;
    });
  }

  /**
   * Whether SDL has the window in exclusive fullscreen, regardless of what is wanted next.
   */
  static boolean exclusive(long window) {
    return Boolean.TRUE.equals(onWindowThread(() -> exclusiveNow(window)));
  }

  private static boolean exclusiveNow(long window) {
    return ((Long) invoke(flags, window) & SDL_WINDOW_FULLSCREEN) != 0 && invoke(fullscreenMode, window) != null;
  }

  /**
   * Invoked when the game goes to the background. Minimizes exclusive fullscreen, so the desktop has its own mode back.
   */
  static void background(long window) {
    onWindowThread(() -> {
      if (((Long) invoke(flags, window) & SDL_WINDOW_MINIMIZED) != 0) WindowsFullscreen.restoreMonitor(false);
      return null;
    });
  }

  /**
   * Invoked when the game returns from the background.
   *
   * <p>SDL sets the mode again but can keep the window at the desktop's size, which left the game cropped.
   */
  static void foreground(long window) {
    onWindowThread(() -> {
      if (exclusiveNow(window) && ((Long) invoke(flags, window) & SDL_WINDOW_MINIMIZED) == 0)
        WindowsFullscreen.cover(WindowsFullscreen.sdlHandle(window));
      return null;
    });
  }

  private static Rectangle windowBounds(long window) {
    IntBuffer first = org.lwjgl.BufferUtils.createIntBuffer(1), second = org.lwjgl.BufferUtils.createIntBuffer(1);
    if (!(Boolean) invoke(windowPosition, window, first, second)) return null;
    int x = first.get(0), y = second.get(0);
    if (!(Boolean) invoke(windowSize, window, first, second)) return null;
    return new Rectangle(x, y, first.get(0), second.get(0));
  }

  public static State read(long window, Placement placement) {
    return onWindowThread(() -> {
      invoke(sync, window);
      long state = invoke(flags, window);
      boolean fullscreen = (state & SDL_WINDOW_FULLSCREEN) != 0;
      long hwnd = WindowsFullscreen.sdlHandle(window);
      WindowsFullscreen.mark(hwnd, fullscreen);
      if (exclusiveNow(window)) WindowsFullscreen.monitorChanged(hwnd);
      if ((state & SDL_WINDOW_HIDDEN) != 0) return null;
      if (placement != null && !fullscreen) {
        Rectangle bounds = placement.bounds;
        boolean restored = placement.windows != null && placement.windows.restore(hwnd);
        if (!restored && bounds != null && (state & (SDL_WINDOW_MINIMIZED | SDL_WINDOW_MAXIMIZED)) == 0) {
          invoke(setSize, window, bounds.width, bounds.height);
          invoke(setPosition, window, bounds.x, bounds.y);
        }
        invoke(sync, window);
      }
      IntBuffer width = org.lwjgl.BufferUtils.createIntBuffer(1), height = org.lwjgl.BufferUtils.createIntBuffer(1);
      if (!(Boolean) invoke(windowSize, window, width, height)) return null;
      int w = width.get(0), h = height.get(0);
      if (!(Boolean) invoke(pixelSize, window, width, height)) return null;
      return new State(fullscreen, w, h, width.get(0), height.get(0));
    });
  }

  private static <T> T onWindowThread(Supplier<T> action) {
    try {
      if (call == null) {
        Class<?> video = Class.forName("org.lwjgl.sdl.SDLVideo");
        sync = video.getMethod("SDL_SyncWindow", long.class);
        flags = video.getMethod("SDL_GetWindowFlags", long.class);
        windowSize = video.getMethod("SDL_GetWindowSize", long.class, IntBuffer.class, IntBuffer.class);
        pixelSize = video.getMethod("SDL_GetWindowSizeInPixels", long.class, IntBuffer.class, IntBuffer.class);
        windowPosition = video.getMethod("SDL_GetWindowPosition", long.class, IntBuffer.class, IntBuffer.class);
        setSize = video.getMethod("SDL_SetWindowSize", long.class, int.class, int.class);
        setPosition = video.getMethod("SDL_SetWindowPosition", long.class, int.class, int.class);
        fullscreenMode = video.getMethod("SDL_GetWindowFullscreenMode", long.class);
        call = Class.forName("pl.tomgirl.pylon.window.MainThread").getMethod("call", Supplier.class);
      }
      return invoke(call, action);
    } catch (ReflectiveOperationException | LinkageError | IllegalStateException error) {
      dev.sui.Sui.reportOnce("fullscreen window", error);
      return null;
    }
  }

  @SuppressWarnings("unchecked")
  private static <T> T invoke(Method method, Object... args) {
    try {
      return (T) method.invoke(null, args);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  public static final class State {
    public final boolean fullscreen;
    public final int width, height, framebufferWidth, framebufferHeight;

    private State(boolean fullscreen, int width, int height, int framebufferWidth, int framebufferHeight) {
      this.fullscreen = fullscreen;
      this.width = width;
      this.height = height;
      this.framebufferWidth = framebufferWidth;
      this.framebufferHeight = framebufferHeight;
    }
  }
}
