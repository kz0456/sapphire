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

/**
 * The wire format of protocol 47.
 *
 * <p>For each section, a chunk body has 8192 bytes of blocks and 2048 each of block light and sky light, followed by the
 * biomes.
 */
public final class WireAdapterImpl implements WireAdapter {
  private static final int[] SKY = {8192, 2048, 2048}, NO_SKY = {8192, 2048};
  private static final int BIOMES = 256;
  private static final PacketKind[] KINDS = new PacketKind[0x4A];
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
    // keep alive, disconnect, compression, tab header, resource pack
    for (int id : new int[] {0x00, 0x40, 0x46, 0x47, 0x48}) KINDS[id] = PacketKind.NETTY_ONLY;
  }

  @Override
  public int protocol() {
    return 47;
  }

  @Override
  public String gameVersion() {
    return "1.8.9";
  }

  @Override
  public PacketKind kind(int id) {
    return id >= 0 && id < KINDS.length ? KINDS[id] : PacketKind.OTHER;
  }

  @Override
  public boolean playable(int id) {
    // chat, tab completion and opening the sign editor are left out as well
    return id > 0 && id < KINDS.length && (kind(id) != PacketKind.NETTY_ONLY || id == 0x47) && id != 0x02 && id != 0x36 && id != 0x3A;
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
        long at = in.i64();
        block(store, (int) (at >> 38), (int) (at >> 26) & 0xFFF, (int) (at << 38 >> 38), in.varint());
        break;
      case MULTI_BLOCK:
        int cx = in.i32(), cz = in.i32();
        for (int left = in.varint(); left > 0; left--) {
          int where = in.u16();
          block(store, cx << 4 | where >> 12, where & 255, cz << 4 | where >> 8 & 15, in.varint());
        }
        break;
      case EXPLOSION:
        int x = (int) in.f32(), y = (int) in.f32(), z = (int) in.f32();
        in.f32();
        for (int left = in.i32(); left > 0; left--) block(store, x + (byte) in.u8(), y + (byte) in.u8(), z + (byte) in.u8(), 0);
        break;
      default:
    }
  }

  private static void chunk(PacketReader in, ChunkStore store) throws IOException {
    int x = in.i32(), z = in.i32();
    boolean full = in.u8() != 0;
    int mask = in.u16(), size = in.varint();
    if (full && mask == 0) {
      store.remove(x, z);
      return;
    }
    body(store, x, z, full, mask, in, size);
  }

  private static void bulk(PacketReader in, ChunkStore store) throws IOException {
    boolean sky = in.u8() != 0;
    int count = in.varint();
    if (count < 0 || count > in.remaining() / 10) throw new IOException(count + " chunks");
    int[] head = new int[count * 3];
    for (int i = 0; i < head.length; i += 3) {
      head[i] = in.i32();
      head[i + 1] = in.i32();
      head[i + 2] = in.u16();
    }
    for (int i = 0; i < head.length; i += 3)
      body(store, head[i], head[i + 1], true, head[i + 2], in, Sections.length(sky ? SKY : NO_SKY, head[i + 2]) + BIOMES);
  }

  /**
   * Reads the body of a chunk, of which the game uses as many bytes as its world needs.
   */
  private static void body(ChunkStore store, int x, int z, boolean full, int mask, PacketReader in, int size) throws IOException {
    int[] parts = parts(store);
    int needed = Sections.length(parts, mask) + (full ? BIOMES : 0);
    int start = in.skip(size);
    if (size < needed) {
      store.unknown(x, z);
      return;
    }
    if (full) {
      store.put(x, z, mask, Arrays.copyOfRange(in.data, start, start + needed));
      return;
    }
    ColumnData c = store.edit(x, z);
    // the game drops it as well
    if (c == null) return;
    for (int section = 0; section < 16; section++) if ((mask & ~c.mask & 1 << section) != 0) add(c, parts, section);
    Sections.copy(in.data, start, mask, c.raw, c.mask, parts);
    // new light came with it, but the edges to what the client changed itself are checked again
    for (int section = 0; section < 16; section++) if ((mask & 1 << section) != 0) store.edited(x, z, ColumnData.pack(0, section << 4, 0));
  }

  private static void add(ColumnData c, int[] parts, int section) {
    c.raw = Sections.insert(c.raw, parts, c.mask, section, 0, 0, 0xFF);
    c.mask |= 1 << section;
  }

  private static void block(ChunkStore store, int x, int y, int z, int state) {
    if (y < 0 || y > 255) return;
    ColumnData c = store.edit(x >> 4, z >> 4);
    if (c == null) return;
    int section = y >> 4;
    if ((c.mask & 1 << section) == 0) {
      // air in an empty section
      if (state >> 4 == 0) return;
      add(c, parts(store), section);
    }
    int at = Sections.at(SKY, c.mask, 0, section) + ((y & 15) << 8 | (z & 15) << 4 | x & 15) * 2;
    c.raw[at] = (byte) state;
    c.raw[at + 1] = (byte) (state >> 8);
    store.edited(x >> 4, z >> 4, ColumnData.pack(x, y, z));
  }

  @Override
  public byte[] chunkPacket(int x, int z, ColumnData data, boolean sky) {
    // as a single chunk this would unload it
    if (data.mask == 0)
      return new PacketWriter(0x26, data.raw.length + 16).u8(sky ? 1 : 0).varint(1).i32(x).i32(z).u16(0).bytes(data.raw).done();
    return new PacketWriter(0x21, data.raw.length + 16).i32(x).i32(z).u8(1).u16(data.mask).varint(data.raw.length).bytes(data.raw).done();
  }

  @Override
  public byte[] unloadPacket(int x, int z) {
    return new PacketWriter(0x21, 16).i32(x).i32(z).u8(1).u16(0).varint(0).done();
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
      int[] ids = new int[Math.min(in.varint(), in.remaining())];
      for (int i = 0; i < ids.length; i++) ids[i] = in.varint();
      return ids;
    } catch (IOException | NegativeArraySizeException e) {
      return NONE;
    }
  }
}
