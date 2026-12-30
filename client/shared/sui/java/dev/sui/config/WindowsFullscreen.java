package dev.sui.config;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import java.util.Arrays;

/**
 * Keeps the native window placement and taskbar state right across fullscreen switches.
 */
final class WindowsFullscreen {
  private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");

  private WindowsFullscreen() {}

  /**
   * Returns the native handle of an SDL window.
   *
   * <p>SDL window properties are read on Pylon's window thread.
   */
  static long sdlHandle(long window) {
    if (!WINDOWS) return 0;
    try {
      Class<?> video = Class.forName("org.lwjgl.sdl.SDLVideo");
      Class<?> properties = Class.forName("org.lwjgl.sdl.SDLProperties");
      int id = (Integer) video.getMethod("SDL_GetWindowProperties", long.class).invoke(null, window);
      String key = (String) video.getField("SDL_PROP_WINDOW_WIN32_HWND_POINTER").get(null);
      return (Long) properties.getMethod("SDL_GetPointerProperty", int.class, CharSequence.class, long.class)
          .invoke(null, id, key, 0L);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("fullscreen window", error);
      return 0;
    }
  }

  /**
   * Holds the window's normal bounds.
   *
   * <p>{@code WINDOWPLACEMENT} keeps these even when the visible window is maximized. Its rectangle uses workspace
   * coordinates, so it is given back to Windows unchanged.
   */
  static final class Placement {
    private static final int SIZE = 44, FLAGS = 4, SHOW = 8, NORMAL_RECT = 28;
    private static final int SW_SHOWNORMAL = 1, SW_SHOWMINIMIZED = 2, SW_SHOWMAXIMIZED = 3, SW_SHOWMINNOACTIVE = 7;
    private static final int WPF_RESTORETOMAXIMIZED = 2;
    private final Memory data = new Memory(SIZE);

    private Placement() {
      data.setInt(0, SIZE);
    }

    private boolean read(long hwnd) {
      return NativeLibrary.getInstance("user32").getFunction("GetWindowPlacement")
          .invokeInt(new Object[] {new Pointer(hwnd), data}) != 0;
    }

    private boolean windowed() {
      int show = data.getInt(SHOW);
      return show == SW_SHOWNORMAL || show == SW_SHOWMAXIMIZED;
    }

    boolean restore(long hwnd) {
      if (hwnd == 0) return false;
      try {
        Placement current = new Placement();
        if (!current.read(hwnd)) return false;
        int show = current.data.getInt(SHOW);
        int[] bounds = data.getIntArray(NORMAL_RECT, 4);
        if (show == data.getInt(SHOW) && Arrays.equals(bounds, current.data.getIntArray(NORMAL_RECT, 4))) return true;
        Memory target = data;
        // a toggle caused by losing focus must fix the restore target without reopening the game
        if (show == SW_SHOWMINIMIZED) {
          target = current.data;
          target.write(NORMAL_RECT, bounds, 0, bounds.length);
          target.setInt(FLAGS, data.getInt(SHOW) == SW_SHOWMAXIMIZED ? WPF_RESTORETOMAXIMIZED : 0);
          target.setInt(SHOW, SW_SHOWMINNOACTIVE);
        }
        return NativeLibrary.getInstance("user32").getFunction("SetWindowPlacement")
            .invokeInt(new Object[] {new Pointer(hwnd), target}) != 0;
      } catch (RuntimeException | LinkageError error) {
        dev.sui.Sui.reportOnce("restore window placement", error);
        return false;
      }
    }
  }

  static Placement capture(long hwnd) {
    if (!WINDOWS || hwnd == 0) return null;
    try {
      Placement placement = new Placement();
      return placement.read(hwnd) && placement.windowed() ? placement : null;
    } catch (RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("save window placement", error);
      return null;
    }
  }

  /**
   * The monitor whose mode was changed by exclusive fullscreen, or null when there is none.
   */
  private static WString changedMonitor;

  static void monitorChanged(long hwnd) {
    if (!WINDOWS || hwnd == 0) return;
    try {
      NativeLibrary user32 = NativeLibrary.getInstance("user32");
      Pointer monitor = user32.getFunction("MonitorFromWindow").invokePointer(new Object[] {new Pointer(hwnd), 2});
      Memory info = new Memory(104);
      info.setInt(0, 104);
      if (monitor != null && user32.getFunction("GetMonitorInfoW").invokeInt(new Object[] {monitor, info}) != 0)
        changedMonitor = new WString(info.getString(40, true));
    } catch (RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("fullscreen monitor", error);
    }
  }

  /**
   * Puts the monitor back in the player's own mode if it is not already.
   */
  static void restoreMonitor(boolean done) {
    if (changedMonitor == null) return;
    try {
      NativeLibrary user32 = NativeLibrary.getInstance("user32");
      if (!Arrays.equals(mode(user32, -1), mode(user32, -2)))
        user32.getFunction("ChangeDisplaySettingsExW").invokeInt(new Object[] {changedMonitor, null, null, 0, null});
    } catch (RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("fullscreen monitor", error);
    }
    if (done) changedMonitor = null;
  }

  /**
   * Make the window cover its monitor again after the mode of the monitor changed.
   */
  static void cover(long hwnd) {
    if (!WINDOWS || hwnd == 0) return;
    try {
      NativeLibrary user32 = NativeLibrary.getInstance("user32");
      Pointer window = new Pointer(hwnd);
      Pointer monitor = user32.getFunction("MonitorFromWindow").invokePointer(new Object[] {window, 2});
      Memory info = new Memory(40), rect = new Memory(16);
      info.setInt(0, 40);
      if (monitor == null || user32.getFunction("GetMonitorInfoW").invokeInt(new Object[] {monitor, info}) == 0
          || user32.getFunction("GetWindowRect").invokeInt(new Object[] {window, rect}) == 0) return;
      int[] want = info.getIntArray(4, 4);
      // SWP_NOZORDER | SWP_NOACTIVATE
      if (!Arrays.equals(want, rect.getIntArray(0, 4)))
        user32.getFunction("SetWindowPos").invokeInt(
            new Object[] {window, null, want[0], want[1], want[2] - want[0], want[3] - want[1], 0x14});
    } catch (RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("fullscreen monitor", error);
    }
  }

  /**
   * Returns the size and refresh rate, either as they are now (-1) or as set in Windows (-2).
   */
  private static int[] mode(NativeLibrary user32, int which) {
    // DEVMODEW
    Memory mode = new Memory(220);
    mode.clear();
    mode.setShort(68, (short) 220);
    if (user32.getFunction("EnumDisplaySettingsW").invokeInt(new Object[] {changedMonitor, which, mode}) == 0) return null;
    return new int[] {mode.getInt(172), mode.getInt(176), mode.getInt(184)};
  }

  static void mark(long hwnd, boolean fullscreen) {
    if (!WINDOWS || hwnd == 0) return;
    try {
      Shell.mark(new Pointer(hwnd), fullscreen);
    } catch (RuntimeException | LinkageError error) {
      dev.sui.Sui.reportOnce("fullscreen taskbar", error);
    }
  }

  private static final class Shell {
    private static final int APARTMENT_THREADED = 2, INPROC_SERVER = 1, ALREADY_IN_OTHER_APARTMENT = 0x80010106;
    private static final int NOT_IMPLEMENTED = 0x80004001;

    /**
     * The vtable indices of {@code IUnknown::Release}, {@code ITaskbarList::HrInit} and
     * {@code ITaskbarList2::MarkFullscreenWindow}.
     */
    private static final int RELEASE = 2, INIT = 3, MARK = 8;
    private static final NativeLibrary OLE = NativeLibrary.getInstance("ole32");
    private static final Function INITIALIZE = ole("CoInitializeEx"), UNINITIALIZE = ole("CoUninitialize"),
        CREATE = ole("CoCreateInstance"), PARSE_ID = ole("CLSIDFromString");
    private static final Memory TASKBAR_LIST = guid("{56FDF344-FD6D-11D0-958A-006097C9A090}"),
        TASKBAR_LIST2 = guid("{602D4995-B13A-429B-A66E-1935E44F4317}");

    private static Function ole(String name) {
      return OLE.getFunction(name, Function.ALT_CONVENTION);
    }

    private static Memory guid(String value) {
      Memory id = new Memory(16);
      check(PARSE_ID.invokeInt(new Object[] { new WString(value), id }));
      return id;
    }

    private static Function method(Pointer table, int index) {
      return Function.getFunction(table.getPointer((long) index * Native.POINTER_SIZE), Function.ALT_CONVENTION);
    }

    private static void check(int result) {
      if (result < 0) throw new IllegalStateException("Windows taskbar call failed (" + Integer.toHexString(result) + ")");
    }

    private static void mark(Pointer hwnd, boolean fullscreen) {
      int init = INITIALIZE.invokeInt(new Object[] { null, APARTMENT_THREADED });
      if (init != ALREADY_IN_OTHER_APARTMENT) check(init);
      try {
        PointerByReference result = new PointerByReference();
        check(CREATE.invokeInt(new Object[] { TASKBAR_LIST, null, INPROC_SERVER, TASKBAR_LIST2, result }));
        Pointer taskbar = result.getValue();
        Pointer table = taskbar.getPointer(0);
        try {
          // HrInit can be a stub even if MarkFullscreenWindow is supported
          int initialized = method(table, INIT).invokeInt(new Object[] { taskbar });
          if (initialized != NOT_IMPLEMENTED) check(initialized);
          check(method(table, MARK).invokeInt(new Object[] { taskbar, hwnd, fullscreen ? 1 : 0 }));
        } finally {
          method(table, RELEASE).invokeInt(new Object[] { taskbar });
        }
      } finally {
        if (init >= 0) UNINITIALIZE.invokeVoid(new Object[0]);
      }
    }
  }
}
