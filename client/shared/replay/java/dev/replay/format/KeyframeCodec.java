package dev.replay.format;

import dev.replay.adapter.BlobId;
import java.io.IOException;

/**
 * Reads and writes the {@code KEYFRAME} chunk, which has sections with an id (u8), a length (i32) and content.
 */
final class KeyframeCodec {
  private static final int STATE = 1, COLUMNS = 2;

  private KeyframeCodec() {}

  static byte[] write(byte[] state, ColumnTable t) {
    ByteWriter out = new ByteWriter(state.length + t.x.length * 24 + 32);
    out.u8(STATE).i32(state.length).bytes(state, 0, state.length);
    out.u8(COLUMNS).i32(0);
    int start = out.size, count = Math.min(Format.MAX_COLUMNS, t.x.length);
    out.u8(t.sky ? 1 : 0).varint(count);
    for (int i = 0; i < count; i++) {
      out.svarint(t.x[i]).svarint(t.z[i]).i64(t.blob[i].high).i64(t.blob[i].low);
      int[] changed = t.changed[i];
      out.varint(Math.min(Format.MAX_CHANGED, changed.length));
      for (int k = 0; k < changed.length && k < Format.MAX_CHANGED; k++) out.varint(changed[k]);
    }
    int end = out.size;
    out.size = start - 4;
    out.i32(end - start);
    out.size = end;
    return out.toByteArray();
  }

  static Keyframe read(int tick, byte[] data) throws IOException {
    Keyframe keyframe = new Keyframe();
    keyframe.tick = tick;
    keyframe.columns = new ColumnTable();
    ByteReader in = new ByteReader(data, 0, data.length);
    while (in.remaining() > 0) {
      int id = in.u8(), length = in.i32();
      if (length < 0 || length > in.remaining()) throw Format.damaged("keyframe section of " + length + " bytes");
      if (id == STATE) keyframe.state = in.bytes(length);
      else if (id == COLUMNS) columns(new ByteReader(data, in.position, length), keyframe.columns);
      if (id != STATE) in.position += length;
    }
    if (keyframe.state == null) throw Format.damaged("keyframe without a state");
    return keyframe;
  }

  private static void columns(ByteReader in, ColumnTable t) throws IOException {
    t.sky = in.u8() != 0;
    int count = in.varint();
    if (count < 0 || count > Format.MAX_COLUMNS || count > in.remaining()) throw Format.damaged(count + " columns");
    t.x = new int[count];
    t.z = new int[count];
    t.blob = new BlobId[count];
    t.changed = new int[count][];
    for (int i = 0; i < count; i++) {
      t.x[i] = in.svarint();
      t.z[i] = in.svarint();
      if (Math.abs((long) t.x[i]) > 2_000_000 || Math.abs((long) t.z[i]) > 2_000_000) throw Format.damaged("column outside the world");
      t.blob[i] = new BlobId(in.i64(), in.i64());
      int changed = in.varint();
      if (changed < 0 || changed > Format.MAX_CHANGED) throw Format.damaged(changed + " changed blocks");
      t.changed[i] = new int[changed];
      for (int k = 0; k < changed; k++) {
        t.changed[i][k] = in.varint();
        if (t.changed[i][k] >>> 16 != 0) throw Format.damaged("changed block outside the world");
      }
    }
  }
}
