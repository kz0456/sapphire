package dev.replay.v;

import dev.replay.adapter.OutboundSink;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.EnumPacketDirection;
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
  private boolean open = true;

  ReplayConnection(OutboundSink sink) {
    super(EnumPacketDirection.CLIENTBOUND);
    this.sink = sink;
    // calls channelActive, as other code relies on an open channel
    new EmbeddedChannel(new ChannelHandler[] {this});
    setConnectionState(EnumConnectionState.PLAY);
  }

  @Override
  public void sendPacket(Packet packet) {
    sink.dropped(packet.getClass());
  }

  @Override
  @SafeVarargs
  public final void sendPacket(Packet packet, GenericFutureListener<? extends Future<? super Void>> listener,
      GenericFutureListener<? extends Future<? super Void>>... listeners) {
    sink.dropped(packet.getClass());
  }

  @Override
  public void processReceivedPackets() {}

  @Override
  public void checkDisconnected() {}

  @Override
  public void closeChannel(IChatComponent message) {}

  void close() {
    open = false;
  }

  @Override
  public boolean isChannelOpen() {
    return open;
  }

  @Override
  public boolean isLocalChannel() {
    return false;
  }

  /**
   * Whether the connection is encrypted, as the tab list only shows heads on one that is.
   */
  @Override
  public boolean getIsencrypted() {
    return true;
  }

  @Override
  public void exceptionCaught(ChannelHandlerContext context, Throwable why) {}

  @Override
  public void channelInactive(ChannelHandlerContext context) {}
}
