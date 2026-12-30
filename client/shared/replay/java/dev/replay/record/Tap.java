package dev.replay.record;

import dev.replay.adapter.CaptureAdapter;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Copies what a server sends.
 *
 * <p>The bytes are taken in front of the game's decoder and paired with the packet object behind it. The client thread
 * uses that object to find the bytes again when the game applies the packet. In single-player, there are only objects.
 */
public final class Tap {
  private static final String DECODER = "decoder", HANDLER = "packet_handler", BYTES = "clips_bytes", MARK = "clips_mark";

  /**
   * More packets than the game ever has waiting, which means nobody takes them.
   */
  private static final int MOST = 20_000;

  private static final class Taken {
    final Object packet;
    final byte[] bytes;

    Taken(Object packet, byte[] bytes) {
      this.packet = packet;
      this.bytes = bytes;
    }
  }

  private final CaptureAdapter capture;
  private final Channel channel;

  /**
   * Whether the connection existed before the recorder.
   */
  final boolean late;
  private final ConcurrentLinkedQueue<Taken> taken = new ConcurrentLinkedQueue<>();
  private final AtomicInteger waiting = new AtomicInteger();
  private volatile Throwable problem;

  /**
   * The bytes of the current packet. Only used by the network thread.
   */
  private byte[] frame;

  Tap(CaptureAdapter capture, Channel channel, boolean late) {
    this.late = late;
    this.capture = capture;
    this.channel = channel;
  }

  private final class Bytes extends ChannelInboundHandlerAdapter {
    Tap tap() {
      return Tap.this;
    }

    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
      if (message instanceof ByteBuf) {
        ByteBuf in = (ByteBuf) message;
        frame = new byte[in.readableBytes()];
        in.getBytes(in.readerIndex(), frame);
      }
      context.fireChannelRead(message);
    }
  }

  private final class Mark extends ChannelInboundHandlerAdapter {
    @Override
    public void channelRead(ChannelHandlerContext context, Object message) throws Exception {
      byte[] bytes = frame;
      frame = null;
      if (problem == null) {
        try {
          taken.add(new Taken(message, bytes != null ? bytes : capture.encode(message)));
          if (waiting.incrementAndGet() > MOST) fail(new IllegalStateException(MOST + " packets were never applied"));
        } catch (Exception | LinkageError e) {
          fail(e);
        }
      }
      context.fireChannelRead(message);
    }
  }

  private void fail(Throwable why) {
    problem = why;
    taken.clear();
  }

  /**
   * Attach the tap to the connection.
   *
   * <p>This runs on the network thread, either now or soon.
   */
  void attach() {
    onNetwork(() -> {
      ChannelPipeline line = channel.pipeline();
      if (line.get(MARK) != null || line.get(HANDLER) == null) return;
      if (line.get(DECODER) != null) line.addBefore(DECODER, BYTES, new Bytes());
      line.addBefore(HANDLER, MARK, new Mark());
    });
  }

  /**
   * Move the tap behind the compression handler when the server switches compression on.
   *
   * <p>Must be called on the network thread.
   */
  public static void compressed(ChannelPipeline line) {
    ChannelHandler bytes = line.get(BYTES);
    if (!(bytes instanceof Bytes) || line.get(DECODER) == null) return;
    Tap tap = ((Bytes) bytes).tap();
    line.remove(BYTES);
    // netty does not accept a handler a second time
    line.addBefore(DECODER, BYTES, tap.new Bytes());
  }

  void detach() {
    onNetwork(() -> {
      ChannelPipeline line = channel.pipeline();
      if (line.get(BYTES) != null) line.remove(BYTES);
      if (line.get(MARK) != null) line.remove(MARK);
      taken.clear();
    });
  }

  private void onNetwork(Runnable work) {
    if (channel.eventLoop().inEventLoop()) work.run();
    else if (!channel.eventLoop().isShutdown()) channel.eventLoop().execute(work);
  }

  Throwable problem() {
    return problem;
  }

  boolean holds(Object packet) {
    for (Taken t : taken) if (t.packet == packet) return true;
    return false;
  }

  /**
   * Returns the bytes of a packet that is applied now, or null if it was not seen.
   *
   * @param passed Receives the packets before it, which were never applied.
   */
  byte[] take(Object packet, Consumer<byte[]> passed) {
    if (!holds(packet)) return null;
    while (true) {
      Taken t = taken.poll();
      if (t == null) return null;
      waiting.decrementAndGet();
      if (t.packet == packet) return t.bytes;
      passed.accept(t.bytes);
    }
  }
}
