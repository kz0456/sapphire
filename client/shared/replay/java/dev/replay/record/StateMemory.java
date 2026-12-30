package dev.replay.record;

import dev.replay.adapter.PacketKind;
import dev.replay.adapter.WireAdapter;
import dev.replay.format.PacketReader;
import dev.replay.format.PacketWriter;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers what the applied packets said and the game does not keep, which is join and respawn, how entities were
 * spawned, the open window and the maps.
 *
 * <p>Must be used from the worker thread, except for {@link #knows}.
 */
public final class StateMemory {
  private static final int JOIN = 0x01, RESPAWN = 0x07, PLAYER = 0x0C, OBJECT = 0x0E, MOB = 0x0F, ORB = 0x11,
      OPEN = 0x2D, CLOSE = 0x2E, PROPERTY = 0x31, MAP = 0x34, PAYLOAD = 0x3F;
  private static final int SIDE = 128, MAX_MAPS = 4096;

  private final WireAdapter wire;
  private final boolean old;
  private final Map<Integer, byte[]> spawns = new ConcurrentHashMap<>();
  private final Map<Integer, MapImage> maps = new TreeMap<>();
  private final Map<Integer, byte[]> properties = new TreeMap<>();
  private byte[] join, respawn, window, trades;
  private int dimension;

  private static final class MapImage {
    final byte[] colours = new byte[SIDE * SIDE];
    int scale;

    /**
     * The icons as they are in the packet.
     */
    byte[] icons = {};
  }

  public StateMemory(WireAdapter wire) {
    this.wire = wire;
    old = wire.protocol() < 47;
  }

  public void forget() {
    join = respawn = null;
    world();
    maps.clear();
  }

  private void world() {
    spawns.clear();
    properties.clear();
    window = trades = null;
    if (!old) maps.clear();
  }

  public byte[] join() {
    return join;
  }

  public byte[] respawn() {
    return respawn;
  }

  /**
   * Whether the entity can be created again from its packet.
   *
   * <p>Can be called on any thread.
   */
  public boolean knows(int entity) {
    return spawns.containsKey(entity);
  }

  public void applied(byte[] packet, int off, int len) {
    try {
      PacketReader in = new PacketReader(packet, off, len);
      int id = in.varint();
      switch (id) {
        case JOIN:
          forget();
          join = Arrays.copyOfRange(packet, off, off + len);
          in.skip(5);
          dimension = (byte) in.u8();
          break;
        case RESPAWN:
          respawn = Arrays.copyOfRange(packet, off, off + len);
          int next = in.i32();
          if (next != dimension) world();
          dimension = next;
          break;
        case OPEN:
          window = Arrays.copyOfRange(packet, off, off + len);
          properties.clear();
          trades = null;
          break;
        case CLOSE:
          window = trades = null;
          properties.clear();
          break;
        case PROPERTY:
          in.u8();
          properties.put(in.u16(), Arrays.copyOfRange(packet, off, off + len));
          break;
        case MAP:
          map(in);
          break;
        case PAYLOAD:
          if (string(in).equals("MC|TrList")) trades = Arrays.copyOfRange(packet, off, off + len);
          break;
        default:
          PacketKind kind = wire.kind(id);
          if (kind == PacketKind.SPAWN) spawns.put(wire.spawnedEntity(packet, off, len), Arrays.copyOfRange(packet, off, off + len));
          else if (kind == PacketKind.DESTROY) for (int gone : wire.removedEntities(packet, off, len)) spawns.remove(gone);
      }
    } catch (IOException e) {
      // the game could not read it either
    }
  }

  private static String string(PacketReader in) throws IOException {
    int length = in.varint(), at = in.skip(length);
    return new String(in.data, at, length, java.nio.charset.StandardCharsets.UTF_8);
  }

  /**
   * Returns the packet that created the entity, moved to a place in fixed point. Null if it was never seen.
   */
  public byte[] spawn(int entity, int x, int y, int z) throws IOException {
    byte[] packet = spawns.get(entity);
    return packet == null ? null : moved(packet, x, y, z);
  }

  /**
   * Returns a spawn packet moved to another place.
   *
   * <p>Paintings stay where they are.
   */
  public byte[] moved(byte[] packet, int x, int y, int z) throws IOException {
    PacketReader in = new PacketReader(packet, 0, packet.length);
    int kind = in.varint();
    in.varint();
    if (kind == PLAYER) {
      if (old) {
        string(in);
        string(in);
        for (int left = in.varint() * 3; left > 0; left--) string(in);
      } else {
        in.skip(16);
      }
    } else if (kind == OBJECT || kind == MOB) {
      in.skip(1);
    } else if (kind != ORB) {
      return packet;
    }
    int at = in.skip(12);
    byte[] moved = packet.clone();
    i32(moved, at, x);
    i32(moved, at + 4, y);
    i32(moved, at + 8, z);
    return moved;
  }

  private static void i32(byte[] to, int at, int v) {
    to[at] = (byte) (v >> 24);
    to[at + 1] = (byte) (v >> 16);
    to[at + 2] = (byte) (v >> 8);
    to[at + 3] = (byte) v;
  }

  /**
   * Add the packets that open the window with this ID again.
   *
   * <p>Nothing is added if another window was opened last.
   */
  public void window(int id, List<byte[]> out) throws IOException {
    if (window == null) return;
    PacketReader in = new PacketReader(window, 0, window.length);
    in.varint();
    if (in.u8() != (id & 255)) return;
    out.add(window);
    out.addAll(properties.values());
    if (trades != null) out.add(trades);
  }

  private void map(PacketReader in) throws IOException {
    int id = in.varint();
    if (maps.size() >= MAX_MAPS && !maps.containsKey(id)) return;
    MapImage map = maps.computeIfAbsent(id, i -> new MapImage());
    if (old) {
      byte[] data = Arrays.copyOfRange(in.data, in.skip(in.u16()), in.position);
      if (data.length == 0) return;
      if (data[0] == 0 && data.length >= 3) {
        // this is only part of a column
        for (int i = 0; i < data.length - 3; i++) {
          int at = (i + (data[2] & 255)) * SIDE + (data[1] & 255);
          if (at < map.colours.length) map.colours[at] = data[i + 3];
        }
      } else if (data[0] == 1) {
        map.icons = data;
      } else if (data[0] == 2 && data.length > 1) {
        map.scale = data[1];
      }
      return;
    }
    map.scale = in.u8();
    int icons = in.varint(), from = in.skip(icons * 3);
    map.icons = Arrays.copyOfRange(in.data, from, in.position);
    int columns = in.u8();
    if (columns == 0) return;
    int rows = in.u8(), x = in.u8(), y = in.u8(), length = in.varint(), at = in.skip(length);
    for (int i = 0; i < length; i++) {
      int to = (y + i / columns) * SIDE + x + i % columns;
      if (i / columns < rows && to < map.colours.length) map.colours[to] = in.data[at + i];
    }
  }

  public void maps(List<byte[]> out) {
    for (Map.Entry<Integer, MapImage> entry : maps.entrySet()) {
      MapImage map = entry.getValue();
      if (old) {
        for (int x = 0; x < SIDE; x++) {
          byte[] column = new byte[SIDE + 3];
          column[1] = (byte) x;
          for (int y = 0; y < SIDE; y++) column[y + 3] = map.colours[y * SIDE + x];
          out.add(oldMap(entry.getKey(), column));
        }
        out.add(oldMap(entry.getKey(), new byte[] {2, (byte) map.scale}));
        if (map.icons.length > 0) out.add(oldMap(entry.getKey(), map.icons));
        continue;
      }
      out.add(new PacketWriter(MAP, map.colours.length + 64).varint(entry.getKey()).u8(map.scale)
          .varint(map.icons.length / 3).bytes(map.icons).u8(SIDE).u8(SIDE).u8(0).u8(0)
          .varint(map.colours.length).bytes(map.colours).done());
    }
  }

  private static byte[] oldMap(int id, byte[] data) {
    return new PacketWriter(MAP, data.length + 8).varint(id).u16(data.length).bytes(data).done();
  }
}
