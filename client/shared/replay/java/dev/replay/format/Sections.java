package dev.replay.format;

import java.util.Arrays;

/**
 * Calculates where things are in a chunk body.
 *
 * <p>A body has the first part (such as blocks or light) of every section in the mask, then the next part of every
 * section, followed by something both versions keep as it is. {@code parts} holds the bytes of each part per section.
 */
public final class Sections {
  private Sections() {}

  /**
   * Returns the bytes of all sections.
   */
  public static int length(int[] parts, int mask) {
    int each = 0;
    for (int part : parts) each += part;
    return each * Integer.bitCount(mask & 0xFFFF);
  }

  /**
   * Returns the place of a part of a section, which must be in the mask.
   */
  public static int at(int[] parts, int mask, int part, int section) {
    int before = 0;
    for (int i = 0; i < part; i++) before += parts[i];
    return before * Integer.bitCount(mask & 0xFFFF) + parts[part] * Integer.bitCount(mask & (1 << section) - 1);
  }

  /**
   * Returns the body with one more section. Each of its parts is filled with one byte.
   */
  public static byte[] insert(byte[] raw, int[] parts, int mask, int section, int... fill) {
    int more = length(parts, 1), next = mask | 1 << section;
    byte[] out = new byte[raw.length + more];
    int from = 0, to = 0;
    for (int part = 0; part < parts.length; part++) {
      int at = at(parts, next, part, section);
      System.arraycopy(raw, from, out, to, at - to);
      from += at - to;
      Arrays.fill(out, at, at + parts[part], (byte) fill[part]);
      to = at + parts[part];
    }
    System.arraycopy(raw, from, out, to, raw.length - from);
    return out;
  }

  /**
   * Copy the sections of a body over those of another one, which must have all of them.
   */
  public static void copy(byte[] from, int start, int fromMask, byte[] to, int toMask, int[] parts) {
    for (int section = 0; section < 16; section++) {
      if ((fromMask & 1 << section) == 0) continue;
      for (int part = 0; part < parts.length; part++)
        System.arraycopy(from, start + at(parts, fromMask, part, section), to, at(parts, toMask, part, section), parts[part]);
    }
  }
}
