package dev.replay.format;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * A growing little-endian buffer.
 *
 * <p>{@code reset()} keeps the array, so nothing is allocated when it is reused.
 */
public final class ByteWriter {
  public byte[] data;
  public int size;

  public ByteWriter(int capacity) {
    data = new byte[Math.max(16, capacity)];
  }

  public ByteWriter reset() {
    size = 0;
    return this;
  }

  public byte[] toByteArray() {
    return Arrays.copyOf(data, size);
  }

  private void room(int bytes) {
    if (data.length - size < bytes) data = Arrays.copyOf(data, Math.max(data.length * 2, size + bytes));
  }

  public ByteWriter u8(int v) {
    room(1);
    data[size++] = (byte) v;
    return this;
  }

  public ByteWriter u16(int v) {
    return u8(v).u8(v >> 8);
  }

  public ByteWriter i32(int v) {
    return u16(v).u16(v >> 16);
  }

  public ByteWriter i64(long v) {
    return i32((int) v).i32((int) (v >> 32));
  }

  public ByteWriter f32(float v) {
    return i32(Float.floatToRawIntBits(v));
  }

  public ByteWriter f64(double v) {
    return i64(Double.doubleToRawLongBits(v));
  }

  /**
   * Write an unsigned LEB128 value.
   */
  public ByteWriter varint(int v) {
    while ((v & ~0x7F) != 0) {
      u8(v & 0x7F | 0x80);
      v >>>= 7;
    }
    return u8(v);
  }

  /**
   * Write a zigzag encoded value.
   */
  public ByteWriter svarint(int v) {
    return varint(v << 1 ^ v >> 31);
  }

  public ByteWriter bytes(byte[] from, int off, int len) {
    room(len);
    System.arraycopy(from, off, data, size, len);
    size += len;
    return this;
  }

  /**
   * Write the length as a varint, then the text as UTF-8.
   */
  public ByteWriter string(String v) {
    byte[] utf8 = v.getBytes(StandardCharsets.UTF_8);
    return varint(utf8.length).bytes(utf8, 0, utf8.length);
  }
}
