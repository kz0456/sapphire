package dev.replay.format;

import dev.replay.adapter.BlobId;
import dev.replay.adapter.ColumnData;
import dev.replay.api.ReplayError;
import dev.replay.api.Span;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reads a file.
 *
 * <p>Without a valid index, the file is read from the front and everything intact is used. Damage found later is added to
 * {@code info().damaged}. The file is never changed.
 */
public final class ReplayReader implements ReplayFile {
  private final Path path;
  private final long size;
  private final Map<BlobId, FileIndex.Blob> blobs = new HashMap<>();
  private final BitSet broken = new BitSet();
  private FileIndex index = new FileIndex();
  private FileInfo info;
  private FileChannel channel;
  private boolean closed;
  private boolean whole = true;

  /**
   * A small picture of the game at one tick.
   */
  public static final class Picture {
    public int tick, width, height;
    public byte[] jpeg;
  }

  public ReplayReader(File file) throws IOException {
    path = file.toPath();
    channel = FileChannel.open(path, StandardOpenOption.READ);
    try {
      size = channel.size();
      if (size == 0) throw new FormatException(ReplayError.Code.FILE_EMPTY, "empty file", 0);
      if (size < Format.START) throw Format.damaged("only " + size + " bytes");
      ByteReader start = new ByteReader(read(0, Format.START), 0, Format.START);
      if (!Arrays.equals(Format.MAGIC, start.bytes(8))) throw Format.damaged("not a replay file");
      int major = start.u16();
      if (major > Format.MAJOR) throw new FormatException(ReplayError.Code.NEWER_FORMAT, "format " + major, major);
      if (major < Format.MAJOR) throw Format.damaged("format " + major);
      if (!openIndex()) rebuild();
      info.keyframes = index.keyframes();
    } catch (IOException | RuntimeException e) {
      channel.close();
      throw e;
    }
  }

  private byte[] read(long offset, int length) throws IOException {
    if (offset < 0 || length < 0 || offset + length > size) throw Format.damaged("past the end of the file");
    ByteBuffer data = ByteBuffer.allocate(length);
    while (data.hasRemaining()) {
      FileChannel from = channel();
      try {
        if (from.read(data, offset + data.position()) < 0) throw Format.damaged("the file became shorter");
      } catch (ClosedChannelException e) {
        // interrupting one reading thread would close the channel for all of them
        if (closed || Thread.currentThread().isInterrupted()) throw e;
      }
    }
    return data.array();
  }

  private synchronized FileChannel channel() throws IOException {
    if (closed) throw new ClosedChannelException();
    if (!channel.isOpen()) channel = FileChannel.open(path, StandardOpenOption.READ);
    return channel;
  }

  /**
   * Read the payload of a chunk as stored, and check it.
   */
  private byte[] stored(long offset, Format.Header h) throws IOException {
    byte[] data = read(offset + Format.HEADER, h.stored);
    if (Format.crc(data, 0, data.length) != h.crc) throw Format.damaged("a chunk is damaged");
    return data;
  }

  private Format.Header header(long offset) throws IOException {
    if (offset < Format.START || offset + Format.HEADER > size) return null;
    Format.Header h = Format.header(read(offset, Format.HEADER), 0);
    return h == null || offset + Format.HEADER + h.stored > size ? null : h;
  }

  /**
   * Returns the raw payload of a chunk. A chunk which cannot be read is marked as damaged.
   */
  private byte[] payload(int i) throws IOException {
    try {
      Format.Header h = header(index.offset(i));
      if (h == null || h.type != index.type(i)) throw Format.damaged("a chunk is damaged");
      return raw(h, stored(index.offset(i), h));
    } catch (FormatException e) {
      lost(i);
      throw e;
    }
  }

  private static byte[] raw(Format.Header h, byte[] stored) throws IOException {
    return (h.flags & Format.DEFLATED) != 0 ? Format.inflate(stored, 0, stored.length, h.raw) : stored;
  }

  private synchronized void lost(int i) {
    if (broken.get(i)) return;
    broken.set(i);
    whole = false;
    // a lost keyframe only matters if there is none before it to start from
    if (index.type(i) == Format.LOG || index.type(i) == Format.KEYFRAME && keyframeChunk(index.first(i)) < 0)
      damaged(index.first(i), i + 1);
  }

  /**
   * Mark the ticks from this one to the next intact keyframe at or after the chunk as damaged.
   */
  private void damaged(int start, int i) {
    int end = Math.max(info.endTick, start);
    for (; i < index.size(); i++) {
      if (index.type(i) != Format.KEYFRAME || broken.get(i)) continue;
      end = index.first(i);
      break;
    }
    start = Math.max(start, info.startTick);
    end = Math.min(end, info.endTick);
    for (Span known : info.damaged) if (known.start <= start && known.end >= end) return;
    if (end > start && info.damaged.size() < Format.MAX_SPANS) info.damaged.add(new Span(start, end));
  }

  /**
   * Read the index.
   *
   * @return Whether there is a valid one.
   */
  private boolean openIndex() throws IOException {
    if (size < Format.START + Format.TRAILER) return false;
    ByteReader trailer = new ByteReader(read(size - Format.TRAILER, Format.TRAILER), 0, Format.TRAILER);
    long offset = trailer.i64();
    if (!Arrays.equals(Format.END, trailer.bytes(8))) return false;
    try {
      Format.Header h = header(offset);
      if (h == null || h.type != Format.INDEX) return false;
      FileInfo known = new FileInfo();
      known.damaged = new CopyOnWriteArrayList<>();
      index.read(raw(h, stored(offset, h)), blobs, known);
      long before = 0;
      int meta = -1;
      for (int i = 0; i < index.size(); i++) {
        if (index.offset(i) < Format.START || index.offset(i) <= before || index.offset(i) >= offset) throw Format.damaged("chunk outside of the file");
        before = index.offset(i);
        if (index.type(i) == Format.META) meta = i;
      }
      if (meta < 0) throw Format.damaged("no information");
      Format.Header at = header(index.offset(meta));
      if (at == null) throw Format.damaged("no information");
      info = MetaCodec.read(raw(at, stored(index.offset(meta), at)));
      info.marks = known.marks;
      info.takes = known.takes;
      info.screens = known.screens;
      info.breaks = known.breaks;
      info.damaged = known.damaged;
      info.activity = known.activity;
      info.microphone = known.microphone;
      return info.endTick >= info.startTick;
    } catch (IOException e) {
      // thrown by ByteReader for an invalid index
      return false;
    } finally {
      if (info == null || info.endTick < info.startTick) {
        index = new FileIndex();
        blobs.clear();
        info = null;
      }
    }
  }

  /**
   * Rebuild the index by reading all chunks from the front.
   */
  private void rebuild() throws IOException {
    whole = false;
    long at = Format.START;
    int serial = 0;
    // log entries before this place are lost
    boolean hole = false;
    LogScan scan = null;
    FileInfo first = null, newest = null;
    while (at + Format.HEADER <= size) {
      Format.Header h = header(at);
      if (h == null) {
        at = resync(at + 1);
        continue;
      }
      hole |= (h.serial & 0xFF) != (serial & 0xFF);
      serial = h.serial;
      try {
        byte[] raw = raw(h, stored(at, h));
        if (h.type == Format.META) {
          newest = MetaCodec.read(raw);
          if (first == null) first = newest;
        }
        if (scan == null) scan = new LogScan(first == null ? h.first : first.startTick);
        if (h.type == Format.KEYFRAME) scan.keyframe(h.first);
        if (h.type == Format.LOG) scan.block(raw, h.first);
        if (h.type == Format.BLOBS) blobTable(raw);
        boolean log = h.type == Format.LOG || h.type == Format.KEYFRAME;
        if (h.type != Format.INDEX) index.add(h.type, hole && log, at, h.first, h.last);
        if (log) hole = false;
        serial = Format.next(serial, h.type);
      } catch (FormatException e) {
        // the serial stays as it was before this chunk, so the next one reveals the hole
      } catch (IOException e) {
        // thrown by ByteReader for an invalid payload
        if (e.getClass() != IOException.class) throw e;
      }
      at += Format.HEADER + h.stored;
    }
    if (newest == null) throw Format.damaged("no information");
    info = newest;
    if (info.endTick <= info.startTick) info.endTick = Math.max(info.startTick, scan.last);
    scan.finish(info);
    info.damaged = new CopyOnWriteArrayList<>();
    findDamage(scan.last);
  }

  private void findDamage(int last) {
    int tick = info.startTick;
    boolean started = false;
    for (int i = 0; i < index.size(); i++) {
      int type = index.type(i);
      if (type != Format.KEYFRAME && type != Format.LOG) continue;
      if (!started && type == Format.LOG) damaged(info.startTick, i);
      else if (index.hole(i)) damaged(tick, i);
      started = true;
      tick = index.last(i);
    }
    if (last < info.endTick || !started) damaged(Math.min(last, info.endTick), index.size());
  }

  /**
   * Returns the next place that looks like a chunk, or the end.
   */
  private long resync(long from) throws IOException {
    int window = 1 << 20;
    while (from + Format.HEADER <= size) {
      byte[] data = read(from, (int) Math.min(window, size - from));
      for (int i = 0; i + Format.HEADER <= data.length; i++)
        if (data[i] == (byte) Format.SYNC && data[i + 1] == (byte) (Format.SYNC >> 8) && data[i + 2] == (byte) (Format.SYNC >> 16)
            && header(from + i) != null) return from + i;
      from += data.length - Format.HEADER + 1;
    }
    return size;
  }

  private void blobTable(byte[] raw) throws IOException {
    ByteReader in = new ByteReader(raw, 0, raw.length);
    for (int left = in.varint(); left > 0; left--) {
      BlobId id = new BlobId(in.i64(), in.i64());
      FileIndex.Blob blob = new FileIndex.Blob();
      blob.chunk = index.size();
      blob.raw = in.varint();
      blob.length = in.varint();
      blob.position = in.position;
      if (blob.length < 0 || blob.length > in.remaining()) throw Format.damaged("column of " + blob.length + " bytes");
      in.position += blob.length;
      blobs.put(id, blob);
    }
  }

  /**
   * Read every chunk once and mark the damaged ones.
   *
   * @return Whether the whole file is intact.
   */
  public boolean verify() throws IOException {
    for (int i = 0; i < index.size(); i++) {
      try {
        payload(i);
      } catch (FormatException e) {
        // it was marked
      }
    }
    return whole();
  }

  /**
   * Check only the checksums, which is as fast as the disk.
   *
   * @return Whether the whole file is intact.
   */
  public boolean check() throws IOException {
    for (int i = 0; i < index.size(); i++) {
      Format.Header h = header(index.offset(i));
      try {
        if (h == null || h.type != index.type(i)) throw Format.damaged("a chunk is damaged");
        stored(index.offset(i), h);
      } catch (FormatException e) {
        lost(i);
      }
    }
    return whole();
  }

  /**
   * Whether a game is still writing the file.
   */
  public boolean inUse() {
    try {
      return Format.locked(channel());
    } catch (IOException e) {
      return false;
    }
  }

  public static boolean inUse(Path file) {
    try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
      return Format.locked(channel);
    } catch (IOException e) {
      return false;
    }
  }

  /**
   * Whether the file is intact and was finished, as far as known.
   */
  public synchronized boolean whole() {
    return whole;
  }

  /**
   * Write everything intact into a new file with a new index.
   */
  public void repair(File target) throws IOException {
    verify();
    FileIndex good = new FileIndex();
    Map<BlobId, FileIndex.Blob> goodBlobs = new HashMap<>();
    int[] moved = new int[index.size()];
    try (FileChannel out = FileChannel.open(target.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
        StandardOpenOption.TRUNCATE_EXISTING)) {
      write(out, read(0, Format.START));
      boolean hole = false;
      for (int i = 0; i < index.size(); i++) {
        moved[i] = -1;
        hole |= index.hole(i);
        if (index.type(i) == Format.META) continue;
        if (broken.get(i)) {
          hole |= index.type(i) == Format.LOG;
          continue;
        }
        moved[i] = good.size();
        good.add(index.type(i), hole, out.position(), index.first(i), index.last(i));
        if (index.type(i) == Format.LOG || index.type(i) == Format.KEYFRAME) hole = false;
        write(out, read(index.offset(i), Format.HEADER + header(index.offset(i)).stored));
      }
      for (Map.Entry<BlobId, FileIndex.Blob> e : blobs.entrySet()) {
        if (moved[e.getValue().chunk] < 0) continue;
        FileIndex.Blob blob = new FileIndex.Blob(), old = e.getValue();
        blob.chunk = moved[old.chunk];
        blob.position = old.position;
        blob.raw = old.raw;
        blob.length = old.length;
        goodBlobs.put(e.getKey(), blob);
      }
      long[] indexAt = {0};
      ReplayWriter.writeEnd((type, flags, stored, raw, first, last) -> {
        indexAt[0] = out.position();
        if (type == Format.META) good.add(type, false, out.position(), first, last);
        write(out, Format.header(type, flags, 0, stored, stored.length, raw, first, last));
        write(out, stored);
      }, good, goodBlobs, info);
      write(out, new ByteWriter(Format.TRAILER).i64(indexAt[0]).bytes(Format.END, 0, 8).toByteArray());
      out.force(true);
    }
  }

  private static void write(FileChannel out, byte[] data) throws IOException {
    ByteBuffer left = ByteBuffer.wrap(data);
    while (left.hasRemaining()) out.write(left);
  }

  @Override
  public FileInfo info() {
    return info;
  }

  private int keyframeChunk(int tick) {
    int found = -1;
    for (int i = 0; i < index.size(); i++)
      if (index.type(i) == Format.KEYFRAME && index.first(i) <= tick && !broken(i)) found = i;
    return found;
  }

  private synchronized boolean broken(int i) {
    return broken.get(i);
  }

  @Override
  public int keyframeAtOrBefore(int tick) {
    int i = keyframeChunk(tick);
    return i < 0 ? -1 : index.first(i);
  }

  @Override
  public Keyframe keyframe(int tick) throws IOException {
    int i = keyframeChunk(tick);
    if (i < 0 || index.first(i) != tick) throw new FormatException(ReplayError.Code.INTERNAL, "no keyframe at " + tick, tick);
    byte[] payload = payload(i);
    try {
      return KeyframeCodec.read(tick, payload);
    } catch (IOException e) {
      lost(i);
      throw e instanceof FormatException ? e : Format.damaged(e.getMessage());
    }
  }

  @Override
  public ColumnData column(BlobId id) throws IOException {
    FileIndex.Blob blob = blobs.get(id);
    if (blob == null) throw Format.damaged("a column is missing");
    if (blob.length > Format.MAX_BODY) throw Format.damaged("column of " + blob.length + " bytes");
    byte[] stored = read(index.offset(blob.chunk) + Format.HEADER + blob.position, blob.length);
    return Blobs.open(stored, 0, stored.length, blob.raw, id);
  }

  /**
   * Returns the picture nearest to a tick, or null if there is none.
   */
  public Picture picture(int tick) throws IOException {
    int best = -1;
    for (int i = 0; i < index.size(); i++)
      if (index.type(i) == Format.THUMBNAIL && !broken(i)
          && (best < 0 || Math.abs((long) index.first(i) - tick) < Math.abs((long) index.first(best) - tick))) best = i;
    if (best < 0) return null;
    byte[] payload = payload(best);
    ByteReader in = new ByteReader(payload, 0, payload.length);
    Picture picture = new Picture();
    // this is in the header too, which is the one that counts for clips
    in.i32();
    picture.tick = index.first(best);
    picture.width = in.varint();
    picture.height = in.varint();
    if (picture.width < 1 || picture.width > Format.MAX_PICTURE || picture.height < 1 || picture.height > Format.MAX_PICTURE)
      throw Format.damaged("picture of " + picture.width + "x" + picture.height);
    picture.jpeg = in.bytes(in.remaining());
    return picture;
  }

  /**
   * Returns the ticks which have a picture.
   */
  public int[] pictureTicks() {
    int[] ticks = new int[index.size()];
    int count = 0;
    for (int i = 0; i < index.size(); i++) if (index.type(i) == Format.THUMBNAIL && !broken(i)) ticks[count++] = index.first(i);
    return Arrays.copyOf(ticks, count);
  }

  @Override
  public LogCursor cursor(int fromTick) {
    return new Cursor(fromTick);
  }

  @Override
  public void close() throws IOException {
    synchronized (this) {
      closed = true;
    }
    channel.close();
  }

  private enum Next { BLOCK, HOLE, END }

  private final class Cursor implements LogCursor {
    private final int from;
    private final ByteReader block = new ByteReader(new byte[0], 0, 0);
    private final ByteReader entry = new ByteReader(new byte[0], 0, 0);
    private int chunk, tick, type, sub;
    private boolean inTick;

    /**
     * Whether the state is unknown, so this has to continue at the next keyframe.
     */
    private boolean lost;

    Cursor(int from) {
      this.from = from;
      chunk = keyframeChunk(from);
      if (chunk >= 0) {
        tick = index.first(chunk);
        return;
      }
      // this is before the first keyframe
      tick = Integer.MIN_VALUE;
    }

    @Override
    public boolean next() throws IOException {
      while (true) {
        if (block.remaining() == 0) {
          Next found = nextBlock();
          if (found == Next.END) return false;
          if (found == Next.HOLE) return giveBreak();
          continue;
        }
        int before = tick;
        try {
          read();
        } catch (IOException e) {
          lost(chunk);
          block.position = block.end;
          return giveBreak();
        }
        if (type == LogType.BREAK) lost = true;
        if (before >= from) return true;
      }
    }

    private boolean giveBreak() {
      lost = true;
      type = LogType.BREAK;
      sub = -1;
      inTick = false;
      entry.set(new byte[0], 0, 0);
      return true;
    }

    private void read() throws IOException {
      type = block.u8();
      int length = block.varint();
      if (length < 0 || length > block.remaining()) throw Format.damaged("log entry of " + length + " bytes");
      entry.set(block.data, block.position, length);
      block.position += length;
      sub = -1;
      inTick = false;
      if (type == LogType.TICK) {
        int advance = entry.svarint();
        if (advance < 0 || advance > index.last(chunk) - tick) throw Format.damaged("tick outside of its block");
        tick += advance;
      } else if (type == LogType.PACKET) {
        inTick = (entry.u8() & 1) != 0;
        sub = entry.u16();
      } else if (type == LogType.VIEW || type == LogType.CURSOR || type == LogType.KEYS || type == LogType.VOICE) {
        sub = entry.u16();
      }
      sub = Math.min(sub, 999);
    }

    /**
     * Load the next block, if the log continues without a hole.
     */
    private Next nextBlock() throws IOException {
      for (int i = chunk + 1; i < index.size(); i++) {
        int kind = index.type(i);
        if (kind == Format.KEYFRAME) {
          if (broken(i)) continue;
          if (!lost && tick != Integer.MIN_VALUE && index.first(i) != tick) return hole(i - 1);
          lost = false;
          tick = index.first(i);
          chunk = i;
        } else if (kind == Format.LOG && !lost) {
          if (tick == Integer.MIN_VALUE) tick = index.first(i);
          else if (broken(i) || index.hole(i) || index.first(i) != tick) return hole(i);
          chunk = i;
          if (index.last(i) < from) {
            // nothing in it is needed, so it is not read at all
            tick = index.last(i);
            continue;
          }
          try {
            byte[] raw = payload(i);
            block.set(raw, 0, raw.length);
            return Next.BLOCK;
          } catch (FormatException e) {
            return hole(i);
          }
        }
      }
      chunk = index.size();
      return Next.END;
    }

    private Next hole(int after) {
      chunk = after;
      return Next.HOLE;
    }

    @Override
    public int type() {
      return type;
    }

    @Override
    public int tick() {
      return tick;
    }

    @Override
    public int sub() {
      return sub;
    }

    @Override
    public boolean inTick() {
      return inTick;
    }

    @Override
    public byte[] buffer() {
      return entry.data;
    }

    @Override
    public int offset() {
      return entry.position;
    }

    @Override
    public int length() {
      return entry.remaining();
    }

    @Override
    public void close() {
      chunk = index.size();
      block.position = block.end;
    }
  }
}
