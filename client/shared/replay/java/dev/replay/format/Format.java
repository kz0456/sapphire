package dev.replay.format;

import dev.replay.api.ReplayError;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The layout of a .srpl file. Little-endian.
 *
 * <pre>
 * magic 8 bytes, u16 major, u16 minor
 * chunk*     32 bytes header, payload. Append only
 * trailer    u64 offset of the INDEX chunk, 8 bytes END. Only after a clean close
 *
 * <p>header     0 u32 SYNC, 4 u8 type, 5 u8 flags (1 = deflated), 6 u16 serial, 8 u32 stored length, 12 u32 raw length,
 *            16 i32 first tick, 20 i32 last tick, 24 u32 CRC32 of the stored payload, 28 u32 CRC32 of bytes 0-27
 * </pre>
 *
 * <p>The low byte of the serial counts the LOG chunks that came before, the high byte the BLOBS and KEYFRAME chunks. This
 * way a reader of a damaged file knows what the bytes it could not read held.
 */
final class Format {
  static final byte[] MAGIC = {(byte) 0x89, 'S', 'R', 'P', 'L', 13, 10, 26};
  static final byte[] END = {'S', 'R', 'P', 'L', 'E', 'N', 'D', 10};
  static final int MAJOR = 1, MINOR = 0;
  static final int START = 12, HEADER = 32, TRAILER = 16;
  static final int SYNC = 0x9E4352F5;
  static final int DEFLATED = 1;

  static final int META = 1, BLOBS = 2, KEYFRAME = 3, LOG = 4, THUMBNAIL = 5, INDEX = 6, PACK = 7;

  /**
   * The limits against hostile files, checked before anything is allocated.
   */
  static final int MAX_STORED = 64 << 20, MAX_RAW = 64 << 20, MAX_COLUMNS = 4096, MAX_SPANS = 65_536,
      MAX_JSON = 1 << 20, MAX_PICTURE = 640, MAX_CHANGED = 512, MAX_BODY = 2 << 20;

  private static final long LOCK = Long.MAX_VALUE - 1;

  private Format() {}

  static final class Header {
    int type, flags, serial, stored, raw, first, last, crc;
  }

  /**
   * Returns the serial after a chunk of this type.
   */
  static int next(int serial, int type) {
    if (type == LOG) return serial & 0xFF00 | serial + 1 & 0xFF;
    return type == BLOBS || type == KEYFRAME ? serial + 0x100 & 0xFFFF : serial;
  }

  static byte[] header(int type, int flags, int serial, byte[] stored, int length, int raw, int first, int last) {
    ByteWriter out = new ByteWriter(HEADER);
    out.i32(SYNC).u8(type).u8(flags).u16(serial).i32(length).i32(raw).i32(first).i32(last);
    out.i32(crc(stored, 0, length));
    return out.i32(crc(out.data, 0, out.size)).toByteArray();
  }

  /**
   * Read a header, or null if the 32 bytes are not one.
   */
  static Header header(byte[] data, int off) {
    ByteReader in = new ByteReader(data, off, HEADER);
    try {
      if (in.i32() != SYNC) return null;
      Header h = new Header();
      h.type = in.u8();
      h.flags = in.u8();
      h.serial = in.u16();
      h.stored = in.i32();
      h.raw = in.i32();
      h.first = in.i32();
      h.last = in.i32();
      h.crc = in.i32();
      boolean sane = h.stored >= 0 && h.stored <= MAX_STORED && h.raw >= 0 && h.raw <= MAX_RAW && h.last >= h.first;
      return in.i32() == crc(data, off, HEADER - 4) && sane ? h : null;
    } catch (IOException e) {
      return null;
    }
  }

  static int crc(byte[] data, int off, int len) {
    CRC32 crc = new CRC32();
    crc.update(data, off, len);
    return (int) crc.getValue();
  }

  static byte[] deflate(byte[] raw, int length, int level) {
    Deflater deflater = new Deflater(level);
    try {
      deflater.setInput(raw, 0, length);
      deflater.finish();
      ByteWriter out = new ByteWriter(length / 3 + 64);
      byte[] part = new byte[8192];
      while (!deflater.finished()) out.bytes(part, 0, deflater.deflate(part));
      return out.toByteArray();
    } finally {
      deflater.end();
    }
  }

  /**
   * Inflate to exactly {@code raw} bytes, otherwise throw an exception.
   */
  static byte[] inflate(byte[] data, int off, int len, int raw) throws IOException {
    // deflate cannot shrink more than 1032 times, so a small file cannot request a lot of memory
    if (raw < 0 || raw > MAX_RAW || raw > len * 1032L + 64) throw damaged(len + " bytes cannot hold " + raw);
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(data, off, len);
      byte[] out = new byte[raw];
      int at = 0;
      while (at < raw) {
        int n = inflater.inflate(out, at, raw - at);
        if (n == 0) throw damaged("compressed data ends early");
        at += n;
      }
      if (!inflater.finished() && inflater.inflate(new byte[1]) > 0) throw damaged("more data than stated");
      return out;
    } catch (DataFormatException e) {
      throw damaged(e.toString());
    } finally {
      inflater.end();
    }
  }

  /**
   * Lock a place far behind the end, which tells other games that the file is still being written.
   */
  static void lock(FileChannel channel) {
    try {
      channel.tryLock(LOCK, 1, false);
    } catch (IOException e) {
    }
  }

  static boolean locked(FileChannel channel) throws IOException {
    try (FileLock lock = channel.tryLock(LOCK, 1, true)) {
      return lock == null;
    } catch (OverlappingFileLockException e) {
      return true;
    }
  }

  static FormatException damaged(String message) {
    return new FormatException(ReplayError.Code.FILE_DAMAGED, message, 0);
  }
}
