package dev.sui.feature.rawinput;

import com.sun.jna.Function;
import com.sun.jna.Platform;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;

/**
 * Reads the mouse settings of Windows for the log.
 */
final class PointerSettings {
  private static final int GET_ACCELERATION = 3, GET_SPEED = 0x70;
  private static final int LOCAL_MACHINE = 0x80000002, MULTI_STRING = 0x20;

  /**
   * The drivers that see every mouse movement before Windows does, where programs such as Raw Accel put theirs.
   */
  private static final String MOUSE_CLASS = "SYSTEM\\CurrentControlSet\\Control\\Class\\{4d36e96f-e325-11ce-bfc1-08002be10318}";

  private PointerSettings() {}

  /**
   * Returns the settings as the end of a log line, or nothing outside Windows.
   */
  static String describe() {
    try {
      if (!Platform.isWindows()) return "";
      int[] acceleration = new int[3];
      IntByReference speed = new IntByReference();
      Function read = Function.getFunction("user32", "SystemParametersInfoW");
      read.invokeInt(new Object[] {GET_ACCELERATION, 0, acceleration, 0});
      read.invokeInt(new Object[] {GET_SPEED, 0, speed, 0});
      return ", Windows pointer: acceleration " + (acceleration[2] != 0 ? "on" : "off") + ", speed " + speed.getValue() + " of 20, drivers " + drivers();
    } catch (Throwable unreadable) {
      return ", Windows pointer: " + unreadable;
    }
  }

  private static String drivers() {
    char[] names = new char[512];
    IntByReference size = new IntByReference(names.length * 2);
    int failed = Function.getFunction("advapi32", "RegGetValueW").invokeInt(new Object[] {
        new com.sun.jna.Pointer(LOCAL_MACHINE), new WString(MOUSE_CLASS), new WString("UpperFilters"), MULTI_STRING, null, names, size});
    return failed != 0 ? "unknown (" + failed + ")" : new String(names, 0, size.getValue() / 2).replace('\0', ' ').trim();
  }
}
