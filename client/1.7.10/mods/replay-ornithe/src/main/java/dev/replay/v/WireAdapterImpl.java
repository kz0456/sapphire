package dev.replay.v;

import dev.replay.adapter.ChunkStore;
import dev.replay.adapter.ColumnData;
import dev.replay.adapter.PacketKind;
import dev.replay.adapter.WireAdapter;
import dev.replay.format.PacketReader;
import dev.replay.format.PacketWriter;
import dev.replay.format.Sections;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.Deflater;

/**
 * The wire format of protocol 5.
 *
 * <p>For each section, a chunk body has 4096 bytes of block ids and 2048 each of data values, block light and sky light.
 * Then follow 2048 bytes with the upper id bits for each section of the add mask, and the biomes.
 */
public final class WireAdapterImpl implements WireAdapter {
  private static final int[] SKY = {4096, 2048, 2048, 2048}, NO_SKY = {4096, 2048, 2048};
  private static final int BIOMES = 256, ADD = 2048;
  private static final PacketKind[] KINDS = new PacketKind[0x41];
  private static final int[] NONE = {};

  static {
    Arrays.fill(KINDS, PacketKind.OTHER);
    KINDS[0x01] = PacketKind.JOIN;
    KINDS[0x02] = PacketKind.CHAT;
    KINDS[0x07] = PacketKind.RESPAWN;
    KINDS[0x08] = PacketKind.POSITION;
    for (int id : new int[] {0x0C, 0x0E, 0x0F, 0x10, 0x11}) KINDS[id] = PacketKind.SPAWN;
    KINDS[0x13] = PacketKind.DESTROY;
    KINDS[0x21] = PacketKind.CHUNK;
    KINDS[0x22] = PacketKind.MULTI_BLOCK;
    KINDS[0x23] = PacketKind.BLOCK;
    KINDS[0x26] = PacketKind.CHUNK_BULK;
    KINDS[0x27] = PacketKind.EXPLOSION;
    KINDS[0x34] = PacketKind.MAP;
    KINDS[0x3F] = PacketKind.PAYLOAD;
    // keep alive, spawn point, disconnect: Packet.hasPriority
    for (int id : new int[] {0x00, 0x05, 0x40}) KINDS[id] = PacketKind.NETTY_ONLY;
  }

  @Override
  public int protocol() {
    return 5;
  }

  @Override
  public String gameVersion() {
    return "1.7.10";
  }

  @Override
  public PacketKind kind(int id) {
    return id >= 0 && id < KINDS.length ? KINDS[id] : PacketKind.OTHER;
  }

  @Override
  public boolean playable(int id) {
    // chat, tab completion and opening the sign editor are left out as well
    return id > 0 && id < 0x40 && id != 0x02 && id != 0x36 && id != 0x3A;
  }

  private static int[] parts(ChunkStore store) {
    return store.sky() ? SKY : NO_SKY;
  }

  @Override
  public void applyToChunks(byte[] packet, int off, int len, ChunkStore store) throws IOException {
    PacketReader in = new PacketReader(packet, off, len);
    switch (kind(in.varint())) {
      case JOIN:
        in.skip(5);
        store.clear((byte) in.u8());
        break;
      case RESPAWN:
        int dimension = in.i32();
        if (dimension != store.dimension()) store.clear(dimension);
        break;
      case CHUNK:
        chunk(in, store);
        break;
      case CHUNK_BULK:
        bulk(in, store);
        break;
      case BLOCK:
        int bx = in.i32(), by = in.u8(), bz = in.i32();
        block(store, bx, by, bz, in.varint(), in.u8());
        break;
      case MULTI_BLOCK:
        int cx = in.i32(), cz = in.i32(), count = in.u16();
        in.i32();
        for (; count > 0; count--) {
          int where = in.u16(), state = in.u16();
          block(store, cx << 4 | where >> 12, where & 255, cz << 4 | where >> 8 & 15, state >> 4, state & 15);
        }
        break;
      case EXPLOSION:
        int x = (int) in.f32(), y = (int) in.f32(), z = (int) in.f32();
        in.f32();
        for (int left = in.i32(); left > 0; left--) block(store, x + (byte) in.u8(), y + (byte) in.u8(), z + (byte) in.u8(), 0, 0);
        break;
      default:
    }
  }

  private static int length(int[] parts, int mask, int add) {
    return Sections.length(parts, mask) + ADD * Integer.bitCount(add);
  }

  private static void chunk(PacketReader in, ChunkStore store) throws IOException {
    int x = in.i32(), z = in.i32();
    boolean full = in.u8() != 0;
    int mask = in.u16(), add = in.u16(), size = in.i32();
    if (full && mask == 0) {
      store.remove(x, z);
      return;
    }
    int needed = length(parts(store), mask, add) + (full ? BIOMES : 0);
    byte[] body = in.inflated(size, needed);
    body(store, x, z, full, mask, add, body, 0, body.length);
  }

  private static void bulk(PacketReader in, ChunkStore store) throws IOException {
    int count = in.u16(), size = in.i32();
    boolean sky = in.u8() != 0;
    int data = in.position;
    in.skip(size);
    if (count > in.remaining() / 12) throw new IOException(count + " chunks");
    int[] head = new int[count * 4];
    int total = 0;
    for (int i = 0; i < head.length; i += 4) {
      head[i] = in.i32();
      head[i + 1] = in.i32();
      head[i + 2] = in.u16();
      head[i + 3] = in.u16();
      total += length(sky ? SKY : NO_SKY, head[i + 2], head[i + 3]) + BIOMES;
    }
    byte[] bodies = new PacketReader(in.data, data, size).inflated(size, total);
    int at = 0;
    for (int i = 0; i < head.length; i += 4) {
      int length = length(sky ? SKY : NO_SKY, head[i + 2], head[i + 3]) + BIOMES;
      body(store, head[i], head[i + 1], true, head[i + 2], head[i + 3], bodies, at, Math.min(length, Math.max(0, bodies.length - at)));
      at += length;
    }
  }

  private static void body(ChunkStore store, int x, int z, boolean full, int mask, int add, byte[] from, int start, int size) {
    int[] parts = parts(store);
    int needed = length(parts, mask, add) + (full ? BIOMES : 0);
    if (size < needed || (add & ~mask) != 0) {
      store.unknown(x, z);
      return;
    }
    if (full) {
      store.put(x, z, mask | add << 16, Arrays.copyOfRange(from, start, start + needed));
      return;
    }
    ColumnData c = store.edit(x, z);
    // the game drops it as well
    if (c == null) return;
    for (int section = 0; section < 16; section++) if ((mask & ~c.mask & 1 << section) != 0) add(c, parts, section);
    Sections.copy(from, start, mask, c.raw, c.mask, parts);
    int extra = start + Sections.length(parts, mask);
    for (int section = 0; section < 16; section++) {
      if ((mask & 1 << section) != 0) store.edited(x, z, ColumnData.pack(0, section << 4, 0));
      // the game keeps old upper bits in this case
      if ((add & 1 << section) == 0) continue;
      if ((c.mask >>> 16 & 1 << section) == 0) addUpper(c, parts, section);
      System.arraycopy(from, extra, c.raw, upper(c, parts, section), ADD);
      extra += ADD;
    }
  }

  private static void add(ColumnData c, int[] parts, int section) {
    c.raw = Sections.insert(c.raw, parts, c.mask, section, 0, 0, 0, 0xFF);
    c.mask |= 1 << section;
  }

  private static int upper(ColumnData c, int[] parts, int section) {
    return Sections.length(parts, c.mask) + ADD * Integer.bitCount(c.mask >>> 16 & (1 << section) - 1);
  }

  private static void addUpper(ColumnData c, int[] parts, int section) {
    int at = upper(c, parts, section);
    byte[] raw = new byte[c.raw.length + ADD];
    System.arraycopy(c.raw, 0, raw, 0, at);
    System.arraycopy(c.raw, at, raw, at + ADD, c.raw.length - at);
    c.raw = raw;
    c.mask |= 1 << 16 + section;
  }

  private static void block(ChunkStore store, int x, int y, int z, int id, int data) {
    if (y < 0 || y > 255) return;
    ColumnData c = store.edit(x >> 4, z >> 4);
    if (c == null) return;
    int[] parts = parts(store);
    int section = y >> 4, index = (y & 15) << 8 | (z & 15) << 4 | x & 15;
    if ((c.mask & 1 << section) == 0) {
      // air in an empty section
      if (id == 0) return;
      add(c, parts, section);
    }
    c.raw[Sections.at(parts, c.mask, 0, section) + index] = (byte) id;
    nibble(c.raw, Sections.at(parts, c.mask, 1, section), index, data);
    boolean has = (c.mask >>> 16 & 1 << section) != 0;
    if (id > 255 && !has) addUpper(c, parts, section);
    if (id > 255 || has) nibble(c.raw, upper(c, parts, section), index, id >> 8);
    store.edited(x >> 4, z >> 4, ColumnData.pack(x, y, z));
  }

  private static void nibble(byte[] raw, int start, int index, int value) {
    int at = start + (index >> 1);
    raw[at] = (byte) ((index & 1) == 0 ? raw[at] & 0xF0 | value & 15 : raw[at] & 0x0F | (value & 15) << 4);
  }

  @Override
  public byte[] chunkPacket(int x, int z, ColumnData data, boolean sky) {
    byte[] body = deflate(data.raw);
    // as a single chunk this would unload it
    if ((data.mask & 0xFFFF) == 0)
      return new PacketWriter(0x26, body.length + 32).u16(1).i32(body.length).u8(sky ? 1 : 0).bytes(body).i32(x).i32(z).u16(0).u16(0).done();
    return new PacketWriter(0x21, body.length + 32).i32(x).i32(z).u8(1).u16(data.mask).u16(data.mask >>> 16).i32(body.length).bytes(body).done();
  }

  @Override
  public byte[] unloadPacket(int x, int z) {
    byte[] nothing = deflate(new byte[0]);
    return new PacketWriter(0x21, 32).i32(x).i32(z).u8(1).u16(0).u16(0).i32(nothing.length).bytes(nothing).done();
  }

  private static byte[] deflate(byte[] raw) {
    // only ever opened again on this computer
    Deflater deflater = new Deflater(1);
    try {
      deflater.setInput(raw);
      deflater.finish();
      byte[] out = new byte[raw.length + raw.length / 1000 + 64];
      int length = 0;
      while (!deflater.finished()) length += deflater.deflate(out, length, out.length - length);
      return Arrays.copyOf(out, length);
    } finally {
      deflater.end();
    }
  }

  @Override
  public int spawnedEntity(byte[] packet, int off, int len) {
    try {
      PacketReader in = new PacketReader(packet, off, len);
      return kind(in.varint()) == PacketKind.SPAWN ? in.varint() : -1;
    } catch (IOException e) {
      return -1;
    }
  }

  @Override
  public int[] removedEntities(byte[] packet, int off, int len) {
    try {
      PacketReader in = new PacketReader(packet, off, len);
      if (kind(in.varint()) != PacketKind.DESTROY) return NONE;
      int[] ids = new int[Math.min(in.u8(), in.remaining() / 4)];
      for (int i = 0; i < ids.length; i++) ids[i] = in.i32();
      return ids;
    } catch (IOException e) {
      return NONE;
    }
  }
}
