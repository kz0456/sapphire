package dev.replay.format;

/**
 * Writes Minecraft's own packets, which are big-endian.
 *
 * <p>Varints and bytes are the same as in {@link ByteWriter}.
 */
public final class PacketWriter {
  public final ByteWriter out;

  public PacketWriter(int packetId, int capacity) {
    out = new ByteWriter(capacity).varint(packetId);
  }

  public PacketWriter u8(int v) {
    out.u8(v);
    return this;
  }

  public PacketWriter u16(int v) {
    out.u8(v >> 8).u8(v);
    return this;
  }

  public PacketWriter i32(int v) {
    return u16(v >> 16).u16(v);
  }

  public PacketWriter varint(int v) {
    out.varint(v);
    return this;
  }

  public PacketWriter bytes(byte[] v) {
    out.bytes(v, 0, v.length);
    return this;
  }

  public byte[] done() {
    return out.toByteArray();
  }
}
