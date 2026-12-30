package dev.replay.format;

import dev.replay.adapter.BlobId;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Span;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Where the chunks of a file are, in the order of the file, and what the log says about itself.
 */
final class FileIndex {
  /**
   * The bit added to the type if there is a hole before the chunk.
   */
  private static final int HOLE = 0x80;
  private static final int VERSION = 1, CHUNK_BYTES = 17, BLOB_BYTES = 32;
  private static final HighlightKind[] KINDS = HighlightKind.values();

  /**
   * The place of a column body.
   */
  static final class Blob {
    /**
     * The position is inside the chunk's payload.
     */
    int chunk, position, raw, length;
  }

  private byte[] types = new byte[64];
  private long[] offsets = new long[64];
  private int[] first = new int[64], last = new int[64];
  private int size;

  /**
   * Add a chunk.
   *
   * @param hole Whether log entries between the previous chunk and this one are lost.
   */
  void add(int type, boolean hole, long offset, int firstTick, int lastTick) {
    if (size == types.length) {
      types = Arrays.copyOf(types, size * 2);
      offsets = Arrays.copyOf(offsets, size * 2);
      first = Arrays.copyOf(first, size * 2);
      last = Arrays.copyOf(last, size * 2);
    }
    types[size] = (byte) (hole ? type | HOLE : type);
    offsets[size] = offset;
    first[size] = firstTick;
    last[size++] = lastTick;
  }

  int size() {
    return size;
  }

  void cut(int size) {
    this.size = size;
  }

  int type(int i) {
    return types[i] & ~HOLE & 0xFF;
  }

  boolean hole(int i) {
    return (types[i] & HOLE) != 0;
  }

  long offset(int i) {
    return offsets[i];
  }

  int first(int i) {
    return first[i];
  }

  int last(int i) {
    return last[i];
  }

  int[] keyframes() {
    int count = 0;
    for (int i = 0; i < size; i++) if (type(i) == Format.KEYFRAME) count++;
    int[] ticks = new int[count];
    for (int i = size - 1; i >= 0; i--) if (type(i) == Format.KEYFRAME) ticks[--count] = first[i];
    return ticks;
  }

  byte[] write(Map<BlobId, Blob> blobs, FileInfo info) {
    ByteWriter out = new ByteWriter(4096).u8(VERSION).varint(size);
    for (int i = 0; i < size; i++) out.u8(types[i]).i64(offsets[i]).i32(first[i]).i32(last[i]);
    out.varint(blobs.size());
    for (Map.Entry<BlobId, Blob> e : blobs.entrySet()) {
      Blob b = e.getValue();
      out.i64(e.getKey().high).i64(e.getKey().low).i32(b.chunk).i32(b.position).i32(b.raw).i32(b.length);
    }
    out.varint(info.marks.size());
    for (Highlight m : info.marks) out.u8(m.kind.ordinal()).svarint(m.tick).i32(m.argb).varint(m.count).string(m.label);
    spans(out, info.takes);
    spans(out, info.screens);
    spans(out, info.breaks);
    spans(out, info.damaged);
    out.varint(info.activity.length);
    for (float a : info.activity) out.u8(Math.round(a * 255));
    return out.u8(info.microphone ? 1 : 0).toByteArray();
  }

  private static void spans(ByteWriter out, List<Span> spans) {
    out.varint(spans.size());
    for (Span s : spans) out.svarint(s.start).varint(s.length());
  }

  /**
   * Fill this index, the blobs and the second part of the info.
   */
  void read(byte[] data, Map<BlobId, Blob> blobs, FileInfo info) throws IOException {
    ByteReader in = new ByteReader(data, 0, data.length);
    if (in.u8() != VERSION) throw Format.damaged("unknown index");
    for (int left = count(in, Integer.MAX_VALUE, CHUNK_BYTES); left > 0; left--) {
      int type = in.u8();
      add(type & ~HOLE, (type & HOLE) != 0, in.i64(), in.i32(), in.i32());
    }
    for (int left = count(in, Integer.MAX_VALUE, BLOB_BYTES); left > 0; left--) {
      BlobId id = new BlobId(in.i64(), in.i64());
      Blob blob = new Blob();
      blob.chunk = in.i32();
      blob.position = in.i32();
      blob.raw = in.i32();
      blob.length = in.i32();
      if (blob.chunk < 0 || blob.chunk >= size || type(blob.chunk) != Format.BLOBS || blob.position < 0 || blob.length < 0)
        throw Format.damaged("column outside of the file");
      blobs.put(id, blob);
    }
    for (int left = count(in, Format.MAX_SPANS, 8); left > 0; left--) {
      int kind = in.u8(), tick = in.svarint(), argb = in.i32(), count = in.varint();
      String label = in.string(1024);
      if (kind < KINDS.length) info.marks.add(new Highlight(KINDS[kind], tick, argb, label, count));
    }
    info.takes = spans(in);
    info.screens = spans(in);
    info.breaks = spans(in);
    info.damaged.addAll(spans(in));
    info.activity = new float[count(in, 1 << 20, 1)];
    for (int i = 0; i < info.activity.length; i++) info.activity[i] = in.u8() / 255F;
    info.microphone = in.u8() != 0;
  }

  private static int count(ByteReader in, int max, int bytesEach) throws IOException {
    int count = in.varint();
    if (count < 0 || count > max || (long) count * bytesEach > in.remaining()) throw Format.damaged(count + " items in the index");
    return count;
  }

  private static List<Span> spans(ByteReader in) throws IOException {
    List<Span> spans = new ArrayList<>();
    for (int left = count(in, Format.MAX_SPANS, 2); left > 0; left--) {
      int start = in.svarint();
      spans.add(new Span(start, start + in.varint()));
    }
    return spans;
  }
}
