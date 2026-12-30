package dev.replay.v;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.EnumPacketDirection;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S3FPacketCustomPayload;

/**
 * Converts packets to and from an id varint and a body.
 *
 * <p>Can be called from any thread.
 */
final class PacketBytes {
  interface Body {
    void write(PacketBuffer out) throws IOException;
  }

  private PacketBytes() {}

  static byte[] of(int id, Body body) throws IOException {
    ByteBuf buffer = Unpooled.buffer(256);
    PacketBuffer out = new PacketBuffer(buffer);
    out.writeVarIntToBuffer(id);
    body.write(out);
    byte[] bytes = new byte[buffer.readableBytes()];
    buffer.readBytes(bytes);
    return bytes;
  }

  /**
   * Returns the bytes of a packet, which the game can still read afterwards.
   */
  static byte[] of(Packet<?> packet) throws IOException {
    Integer id = EnumConnectionState.PLAY.getPacketId(EnumPacketDirection.CLIENTBOUND, packet);
    if (id == null) throw new IOException(packet.getClass().getName() + " is not a packet of the game");
    if (!(packet instanceof S3FPacketCustomPayload)) return of(id, packet::writePacketData);
    PacketBuffer data = ((S3FPacketCustomPayload) packet).getBufferData();
    int position = data.readerIndex();
    try {
      return of(id, packet::writePacketData);
    } finally {
      data.readerIndex(position);
    }
  }
}
