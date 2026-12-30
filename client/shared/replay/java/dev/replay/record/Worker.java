package dev.replay.record;

import dev.replay.adapter.CaptureAdapter;
import dev.replay.adapter.PacketKind;
import dev.replay.adapter.ViewSample;
import dev.replay.adapter.WireAdapter;
import dev.replay.adapter.WorldState;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ByteWriter;
import dev.replay.format.ChunkCopy;
import dev.replay.format.ColumnSource;
import dev.replay.format.ColumnTable;
import dev.replay.format.LogType;
import dev.replay.format.LogWriter;
import dev.replay.format.PacketReader;
import dev.replay.format.Ring;
import dev.replay.format.SegmentStore;
import dev.replay.format.StateCodec;
import dev.replay.format.StateData;
import dev.replay.format.Storage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * The "Replay recorder" thread, which keeps its own copy of the chunks up to date from the packets, compresses the log
 * and joins both into keyframes.
 *
 * <p>There is one for each connection. Everything except for the constructor, {@code take}, {@code give} and {@code end}
 * runs on its thread.
 */
final class Worker implements LogBuffer.Reader {
  private static final int BUFFERS = 64;
  private static final LogBuffer END = new LogBuffer();

  /**
   * What a keyframe consists of besides chunks.
   */
  static final class Moment {
    int tick;
    WorldState state;
    ViewSample view;
    byte[] window;
    int[] clicks;
    List<StateData.HudValue> hud;
  }

  private final CaptureAdapter capture;
  private final WireAdapter wire;
  private final LinkedBlockingQueue<LogBuffer> queue = new LinkedBlockingQueue<>();
  private final ConcurrentLinkedQueue<LogBuffer> idle = new ConcurrentLinkedQueue<>();

  /**
   * The thread of the last connection.
   *
   * <p>It ends before the next one begins, as both write to the same files and memory.
   */
  private static Thread last;

  private final Thread thread;

  /**
   * The thread before this one.
   *
   * <p>Released soon, as it still holds its worker, which holds the one before it.
   */
  private Thread former;
  private final ChunkCopy chunks;
  private final LogWriter log;

  /**
   * Where the pictures come from. Must be used from the client thread.
   */
  private int made;
  private volatile Throwable problem;

  final Ring ring;
  boolean toRing;
  TakeFile file;
  private Microphone microphone;

  /**
   * The time of the last tick, or 0 if there was none yet.
   */
  private long lastTime;
  private final ByteWriter voice = new ByteWriter(600);

  /**
   * Whether a keyframe was written, from which the log can go on.
   */
  private boolean started;

  Worker(CaptureAdapter capture, WireAdapter wire, Storage storage) {
    this.capture = capture;
    this.wire = wire;
    ring = storage.ring();
    chunks = storage.chunkCopy();
    log = storage.log(new SegmentStore() {
      @Override
      public void keyframe(int tick, byte[] state, ColumnTable columns, ColumnSource source) {}

      @Override
      public void block(int firstTick, int lastTick, byte[] deflated, int rawLength) {
        if (toRing) ring.block(firstTick, lastTick, deflated, rawLength);
        if (file != null) file.block(firstTick, lastTick, deflated, rawLength);
      }

      @Override
      public void thumbnail(int tick, int w, int h, byte[] jpeg) {}
    });
    former = last;
    last = thread = new Thread(this::run, "Replay recorder");
    thread.setDaemon(true);
    thread.setPriority(Thread.NORM_PRIORITY - 1);
    thread.start();
  }

  /**
   * Returns an empty buffer, or null if the worker is hopelessly behind.
   */
  LogBuffer take() {
    LogBuffer free = idle.poll();
    if (free != null) return free;
    if (made >= BUFFERS) return null;
    made++;
    return new LogBuffer();
  }

  void give(LogBuffer full) {
    queue.add(full);
  }

  boolean behind() {
    return queue.size() > 8;
  }

  /**
   * End the worker after it handled everything given so far.
   */
  void end() {
    queue.add(END);
  }

  void await(int seconds) throws InterruptedException {
    thread.join(TimeUnit.SECONDS.toMillis(seconds));
  }

  Throwable problem() {
    return problem;
  }

  private void run() {
    try {
      if (former != null) former.join();
      former = null;
      capture.forgetApplied();
      LogBuffer next;
      while ((next = queue.take()) != END) {
        try {
          next.read(this);
        } catch (IOException | RuntimeException | LinkageError | OutOfMemoryError e) {
          failed(e);
        }
        next.reset();
        idle.add(next);
      }
    } catch (InterruptedException e) {
      // nobody does this
    }
    ring.clear();
    chunks.clear(0);
    idle.clear();
    capture.forgetApplied();
  }

  /**
   * Invoked when the worker failed.
   *
   * <p>Calls are still made, as somebody waits for their answer.
   */
  private void failed(Throwable why) {
    if (problem != null) return;
    problem = why;
    started = false;
    ring.clear();
    EngineImpl.LOG.error("The recorder stopped", why);
  }

  @Override
  public void call(Runnable work) {
    try {
      work.run();
    } catch (RuntimeException | LinkageError | OutOfMemoryError e) {
      failed(e);
    }
  }

  @Override
  public void entry(int type, byte[] data, int off, int len) {
    if (started) log.entry(type, data, off, len);
  }

  /**
   * Set the microphone to record, or null for none.
   */
  void listen(Microphone to) {
    microphone = to;
    lastTime = 0;
  }

  /**
   * Write a tick.
   *
   * <p>The voice since the last tick goes in front of it.
   */
  @Override
  public void time(long nanos) {
    if (microphone == null) return;
    microphone.await(nanos);
    for (Microphone.Frame frame; (frame = microphone.next(nanos)) != null;) {
      if (!started || lastTime == 0) continue;
      long sub = (frame.start - lastTime) * 1000 / Math.max(1, nanos - lastTime);
      voice.reset().u16((int) Math.max(0, Math.min(999, sub))).varint(0).string("Microphone").u8(1)
          .bytes(frame.data, 0, frame.data.length);
      log.entry(LogType.VOICE, voice.data, 0, voice.size);
    }
    lastTime = nanos;
  }

  @Override
  public void packet(int sub, boolean inTick, byte[] bytes) {
    if (problem != null) return;
    capture.applied(bytes, 0, bytes.length);
    int id;
    try {
      id = new PacketReader(bytes, 0, bytes.length).varint();
      PacketKind kind = wire.kind(id);
      if (kind != PacketKind.OTHER && kind != PacketKind.SPAWN) wire.applyToChunks(bytes, 0, bytes.length, chunks);
    } catch (IOException e) {
      EngineImpl.LOG.warn("A packet that cannot be read: {}", e.toString());
      return;
    }
    if (started && wire.playable(id) && Secrets.mayKeep(wire, bytes)) log.packet(0, sub, inTick, bytes);
  }

  void column(int x, int z, int mask, byte[] raw) {
    chunks.put(x, z, mask, raw);
  }

  void keyframe(Moment moment) {
    if (problem != null) return;
    byte[] state;
    try {
      StateData data = StateCodec.read(capture.encodeState(moment.state));
      if (data.join == null) throw new IOException("no JoinGame packet");
      data.view = moment.view;
      data.window = moment.window;
      data.clicks = moment.clicks;
      data.hud = moment.hud;
      state = StateCodec.write(data);
    } catch (IOException | RuntimeException e) {
      EngineImpl.LOG.error("The state at tick {} was not kept", moment.tick, e);
      // the log goes on from the last keyframe
      return;
    }
    log.at(moment.tick);
    ColumnTable table = chunks.table();
    if (toRing) ring.keyframe(moment.tick, state, table, chunks);
    if (file != null) file.keyframe(moment.tick, state, table, chunks);
    started = true;
  }

  /**
   * Write a picture.
   *
   * @param pixels The BGRA pixels with the top row first.
   */
  void picture(int tick, int width, int height, byte[] pixels) {
    if (problem != null || !started) return;
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    int[] rgb = new int[width * height];
    for (int i = 0; i < rgb.length; i++) rgb[i] = (pixels[i * 4 + 2] & 255) << 16 | (pixels[i * 4 + 1] & 255) << 8 | pixels[i * 4] & 255;
    image.setRGB(0, 0, width, height, rgb, 0, width);
    ByteArrayOutputStream out = new ByteArrayOutputStream(12 * 1024);
    try (MemoryCacheImageOutputStream to = new MemoryCacheImageOutputStream(out)) {
      if (!ImageIO.write(image, "jpg", to)) return;
    } catch (IOException e) {
      EngineImpl.LOG.warn("A picture was not kept: {}", e.toString());
      return;
    }
    byte[] jpeg = out.toByteArray();
    if (toRing) ring.thumbnail(tick, width, height, jpeg);
    if (file != null) file.thumbnail(tick, width, height, jpeg);
  }

  /**
   * Write everything up to here to the ring and the file.
   */
  void flush() {
    log.flush();
  }

  /**
   * Invoked when nobody needs the log until the next keyframe.
   */
  void idle() {
    log.flush();
    started = false;
  }
}
