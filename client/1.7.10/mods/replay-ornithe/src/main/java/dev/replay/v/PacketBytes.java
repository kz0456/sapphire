package dev.replay.v;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;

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

  static byte[] of(Packet packet) throws IOException {
    Object id = EnumConnectionState.PLAY.m_82122287(true).inverse().get(packet.getClass());
    if (id == null) throw new IOException(packet.getClass().getName() + " is not a packet of the game");
    return of((Integer) id, packet::writePacketData);
  }
}
