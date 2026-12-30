package dev.replay.v;

import dev.replay.adapter.OutboundSink;
import dev.sapphire.replay.ReplayState;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.GenericFutureListener;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.util.IChatComponent;

/**
 * The connection of a replay.
 *
 * <p>Everything the game sends is dropped, and only the replay can close it.
 */
@SuppressWarnings("rawtypes")
final class ReplayConnection extends NetworkManager {
  private final OutboundSink sink;
  private final Consumer<byte[]> handle;
  private final Deque<byte[]> held = new ArrayDeque<>();
  private boolean open = true;

  ReplayConnection(OutboundSink sink, Consumer<byte[]> handle) {
    super(true);
    this.sink = sink;
    this.handle = handle;
    // calls channelActive, as other code relies on an open channel
    new EmbeddedChannel(new ChannelHandler[] {this});
    setConnectionState(EnumConnectionState.PLAY);
  }

  @Override
  public void scheduleOutboundPacket(Packet packet, GenericFutureListener... listeners) {
    sink.dropped(packet.getClass());
  }

  /**
   * Holds a packet that the game took in during its tick, to be applied in the middle of that tick.
   */
  void hold(byte[] packet) {
    held.add(packet);
  }

  @Override
  public void processReceivedPackets() {
    if (!ReplayState.scene) return;
    for (byte[] packet; (packet = held.poll()) != null; ) handle.accept(packet);
  }

  @Override
  public void closeChannel(IChatComponent message) {}

  void close() {
    open = false;
    held.clear();
  }

  @Override
  public boolean isChannelOpen() {
    return open;
  }

  @Override
  public boolean isLocalChannel() {
    return false;
  }

  @Override
  public void exceptionCaught(ChannelHandlerContext context, Throwable why) {}

  @Override
  public void channelInactive(ChannelHandlerContext context) {}
}
