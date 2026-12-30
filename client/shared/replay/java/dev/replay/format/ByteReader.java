package dev.replay.format;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Reads what {@link ByteWriter} wrote.
 *
 * <p>Never reads past the end or allocates more than there is, and throws an {@link IOException} instead.
 */
public final class ByteReader {
  public byte[] data;
  public int position;
  public int end;

  public ByteReader(byte[] data, int off, int len) {
    set(data, off, len);
  }

  public ByteReader set(byte[] data, int off, int len) {
    this.data = data;
    position = off;
    end = off + len;
    return this;
  }

  public int remaining() {
    return end - position;
  }

  /**
   * Check a length read from the file before anything is allocated for it.
   */
  private int need(int bytes) throws IOException {
    if (bytes < 0 || bytes > remaining()) throw new IOException("needs " + bytes + " bytes, has " + remaining());
    return bytes;
  }

  public int u8() throws IOException {
    need(1);
    return data[position++] & 0xFF;
  }

  public int u16() throws IOException {
    return u8() | u8() << 8;
  }

  public int i32() throws IOException {
    return u16() | u16() << 16;
  }

  public long i64() throws IOException {
    return i32() & 0xFFFFFFFFL | (long) i32() << 32;
  }

  public float f32() throws IOException {
    return Float.intBitsToFloat(i32());
  }

  public double f64() throws IOException {
    return Double.longBitsToDouble(i64());
  }

  public int varint() throws IOException {
    int v = 0;
    for (int shift = 0; shift < 35; shift += 7) {
      int b = u8();
      v |= (b & 0x7F) << shift;
      if (b < 0x80) return v;
    }
    throw new IOException("varint too long");
  }

  public int svarint() throws IOException {
    int v = varint();
    return v >>> 1 ^ -(v & 1);
  }

  public byte[] bytes(int len) throws IOException {
    byte[] out = new byte[need(len)];
    System.arraycopy(data, position, out, 0, len);
    position += len;
    return out;
  }

  public String string(int maxBytes) throws IOException {
    int len = need(varint());
    if (len > maxBytes) throw new IOException("text of " + len + " bytes");
    position += len;
    return new String(data, position - len, len, StandardCharsets.UTF_8);
  }
}
