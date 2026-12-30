package dev.replay.format;

import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads Minecraft's own packets, which are big-endian and use varints. Never reads past the end.
 */
public final class PacketReader {
  public final byte[] data;
  public int position;
  public final int end;

  public PacketReader(byte[] data, int off, int len) {
    this.data = data;
    position = off;
    end = off + len;
  }

  public int remaining() {
    return end - position;
  }

  /**
   * Skip bytes.
   *
   * @return The position where these start.
   */
  public int skip(int bytes) throws IOException {
    if (bytes < 0 || bytes > remaining()) throw new IOException("packet needs " + bytes + " bytes, has " + remaining());
    position += bytes;
    return position - bytes;
  }

  public int u8() throws IOException {
    return data[skip(1)] & 0xFF;
  }

  public int u16() throws IOException {
    return u8() << 8 | u8();
  }

  public int i32() throws IOException {
    return u16() << 16 | u16();
  }

  public long i64() throws IOException {
    return (long) i32() << 32 | i32() & 0xFFFFFFFFL;
  }

  public float f32() throws IOException {
    return Float.intBitsToFloat(i32());
  }

  /**
   * Inflate {@code size} bytes.
   *
   * @return At most {@code max} bytes, or less if there are not as many.
   */
  public byte[] inflated(int size, int max) throws IOException {
    int start = skip(size);
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(data, start, size);
      byte[] out = new byte[max];
      int length = 0;
      while (length < max) {
        int n = inflater.inflate(out, length, max - length);
        if (n == 0) return Arrays.copyOf(out, length);
        length += n;
      }
      return out;
    } catch (DataFormatException e) {
      throw new IOException("compressed data is damaged", e);
    } finally {
      inflater.end();
    }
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
}
