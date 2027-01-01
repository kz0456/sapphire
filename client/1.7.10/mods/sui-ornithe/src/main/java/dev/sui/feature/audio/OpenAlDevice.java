package dev.sui.feature.audio;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The output device the game's sound plays on.
 *
 * <p>The device functions only exist in LWJGL 3, which the mod is not compiled against.
 */
final class OpenAlDevice {
  private static final int ALL_DEVICES = 0x1013, CONNECTED = 0x313;

  /**
   * What the sound library opens its device with. Reopening without these could turn on surround sound for headphones.
   */
  private static final int[] ATTRIBUTES = {
    0x1007, 44100,   // ALC_FREQUENCY
    0x1008, 60,      // ALC_REFRESH
    0x1009, 0,       // ALC_SYNC
    0x1992, 0,       // ALC_HRTF_SOFT
    0
  };

  private final Method currentContext, contextDevice, string, integer, strings, reopen;
  private final IntBuffer attributes = ByteBuffer.allocateDirect(ATTRIBUTES.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();

  OpenAlDevice() throws ReflectiveOperationException {
    Class<?> alc = Class.forName("org.lwjgl.openal.ALC10");
    currentContext = alc.getMethod("alcGetCurrentContext");
    contextDevice = alc.getMethod("alcGetContextsDevice", long.class);
    string = alc.getMethod("alcGetString", long.class, int.class);
    integer = alc.getMethod("alcGetInteger", long.class, int.class);
    strings = Class.forName("org.lwjgl.openal.ALUtil").getMethod("getStringList", long.class, int.class);
    reopen = Class.forName("org.lwjgl.openal.SOFTReopenDevice").getMethod("alcReopenDeviceSOFT", long.class, CharSequence.class, IntBuffer.class);
    attributes.put(ATTRIBUTES).flip();
  }

  /**
   * Returns the connected output devices, with the system's default first.
   */
  @SuppressWarnings("unchecked")
  List<String> connected() throws ReflectiveOperationException {
    List<String> names = (List<String>) strings.invoke(null, 0L, ALL_DEVICES);
    return names == null ? Collections.<String>emptyList() : new ArrayList<>(names);
  }

  /**
   * Returns the device in use, or 0 while there is no sound.
   */
  long current() throws ReflectiveOperationException {
    long context = (Long) currentContext.invoke(null);
    return context == 0 ? 0 : (Long) contextDevice.invoke(null, context);
  }

  String name(long device) throws ReflectiveOperationException {
    return (String) string.invoke(null, device, ALL_DEVICES);
  }

  boolean lost(long device) throws ReflectiveOperationException {
    return (Integer) integer.invoke(null, device, CONNECTED) == 0;
  }

  /**
   * Move the game's sound to another device. Everything that is playing goes on.
   *
   * @param name The device to move to, or null for the system's default.
   */
  boolean move(long device, String name) throws ReflectiveOperationException {
    return (Boolean) reopen.invoke(null, device, name, attributes);
  }
}
