package dev.sui.media;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.FloatByReference;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import dev.sui.media.WindowsMedia.Com;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads and changes how loud an app is in the volume mixer, as the media session of Windows has no volume.
 *
 * <p>Must be used on the worker thread of its {@link WindowsMedia}.
 */
final class WindowsVolume implements AutoCloseable {
  /**
   * How long the sliders of an app are kept, and how soon they are searched again if there are none.
   */
  private static final long KEEP = 10_000_000_000L, RETRY = 3_000_000_000L;

  private static final int ENDPOINTS = 3, COUNT = 3, DEVICE = 4, ACTIVATE = 3, SESSIONS = 5, SESSION = 4, PROCESS = 14;
  private static final int SET_LEVEL = 3, LEVEL = 4, SET_MUTE = 5, MUTE = 6;
  private static final int PLAYBACK = 0, ACTIVE = 1, ANY_CONTEXT = 23, LIMITED_INFORMATION = 0x1000;
  private static final Memory ENUMERATOR_CLASS = WindowsMedia.guid("{BCDE0395-E52F-467C-8E3D-C4579291692E}"),
      ENUMERATOR = WindowsMedia.guid("{A95664D2-9614-4F35-A746-DE8DB63617E6}"),
      MANAGER = WindowsMedia.guid("{77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F}"),
      CONTROL = WindowsMedia.guid("{BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D}"),
      VOLUME = WindowsMedia.guid("{87CE5498-68D6-44E5-9215-6DA47EF883D8}");

  /**
   * The sliders of the app, which has several with more than one process or device.
   */
  private final List<Com> sliders = new ArrayList<>();
  private String app;
  private long searched;

  /**
   * Returns the volume from 0 to 1, or -1 if the app makes no sound.
   */
  float read(String app) {
    long age = System.nanoTime() - searched;
    if (!app.equals(this.app) || age > (sliders.isEmpty() ? RETRY : KEEP)) find(app);
    float loudest = -1;
    for (Com slider : sliders) {
      FloatByReference level = new FloatByReference();
      slider.get(LEVEL, level);
      loudest = Math.max(loudest, slider.number(MUTE) != 0 ? 0 : level.getValue());
    }
    return loudest;
  }

  void set(String app, float volume) {
    find(app);
    for (Com slider : sliders) {
      WindowsMedia.check(slider.method(SET_LEVEL).invokeInt(new Object[] {slider.pointer, volume, null}));
      if (volume > 0) WindowsMedia.check(slider.method(SET_MUTE).invokeInt(new Object[] {slider.pointer, 0, null}));
    }
  }

  private void find(String app) {
    close();
    this.app = app;
    searched = System.nanoTime();
    PointerByReference out = new PointerByReference();
    WindowsMedia.check(NativeLibrary.getInstance("ole32").getFunction("CoCreateInstance", Function.ALT_CONVENTION)
        .invokeInt(new Object[] {ENUMERATOR_CLASS, null, ANY_CONTEXT, ENUMERATOR, out}));
    try (Com enumerator = new Com(out.getValue())) {
      WindowsMedia.check(enumerator.method(ENDPOINTS).invokeInt(new Object[] {enumerator.pointer, PLAYBACK, ACTIVE, out}));
      try (Com devices = new Com(out.getValue())) {
        for (int i = 0, count = devices.number(COUNT); i < count; i++)
          try (Com device = devices.item(DEVICE, i)) {
            WindowsMedia.check(device.method(ACTIVATE).invokeInt(new Object[] {device.pointer, MANAGER, ANY_CONTEXT, null, out}));
            try (Com manager = new Com(out.getValue()); Com sessions = manager.object(SESSIONS)) {
              find(sessions);
            }
          }
      }
    }
  }

  private void find(Com sessions) {
    for (int i = 0, count = sessions.number(COUNT); i < count; i++)
      try (Com session = sessions.item(SESSION, i); Com control = session.query(CONTROL)) {
        // a session of several processes reports one of them and a success code that is not zero
        IntByReference process = new IntByReference();
        if (control.method(PROCESS).invokeInt(new Object[] {control.pointer, process}) < 0 || process.getValue() == 0) continue;
        if (belongs(process.getValue())) sliders.add(session.query(VOLUME));
      }
  }

  private boolean belongs(int process) {
    NativeLibrary kernel = NativeLibrary.getInstance("kernel32");
    Pointer handle = kernel.getFunction("OpenProcess", Function.ALT_CONVENTION).invokePointer(new Object[] {LIMITED_INFORMATION, 0, process});
    if (handle == null) return false;
    try {
      Memory text = new Memory(2048);
      IntByReference length = new IntByReference(1024);
      if (kernel.getFunction("QueryFullProcessImageNameW", Function.ALT_CONVENTION).invokeInt(new Object[] {handle, 0, text, length}) != 0
          && matches(app, new String(text.getCharArray(0, length.getValue())))) return true;
      // the program of a store app often has an unrelated name
      length.setValue(1024);
      return kernel.getFunction("GetApplicationUserModelId", Function.ALT_CONVENTION).invokeInt(new Object[] {handle, length, text}) == 0
          && app.equalsIgnoreCase(new String(text.getCharArray(0, Math.max(0, length.getValue() - 1))));
    } finally {
      kernel.getFunction("CloseHandle", Function.ALT_CONVENTION).invokeInt(new Object[] {handle});
    }
  }

  /**
   * Returns whether the name an app gives its media session belongs to this program.
   *
   * <p>It is usually made from the name of the program, such as {@code Spotify.exe}, {@code MSEdge} or
   * {@code com.squirrel.TIDAL.TIDAL}.
   */
  static boolean matches(String app, String path) {
    String name = path.substring(path.lastIndexOf('\\') + 1).toLowerCase(Locale.ROOT);
    if (name.endsWith(".exe")) name = name.substring(0, name.length() - 4);
    // Firefox and its relatives use a hash of their folder
    if (app.matches("[0-9A-F]{15,16}")) return name.matches("firefox|librewolf|waterfox|floorp|zen");
    name = letters(name);
    return name.length() > 3 && letters(app.toLowerCase(Locale.ROOT)).contains(name);
  }

  private static String letters(String text) {
    return text.replaceAll("[^\\p{L}\\p{N}]", "");
  }

  @Override public void close() {
    for (Com slider : sliders) slider.close();
    sliders.clear();
  }
}
