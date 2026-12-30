package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.adapter.BlobId;
import dev.replay.adapter.ChunkStore;
import dev.replay.adapter.ColumnData;
import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.ViewSample;
import dev.replay.adapter.WorldState;
import dev.replay.format.ChunkCopy;
import dev.replay.format.ColumnTable;
import dev.replay.format.Keyframe;
import dev.replay.format.ReplayFile;
import dev.replay.format.StateCodec;
import dev.replay.format.StateData;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * The places a replay can jump back to.
 *
 * <p>A thread of its own follows the packets the replay world receives to know which chunks are loaded, and turns captured
 * states into bytes.
 */
final class Checkpoints {
  /**
   * A state, along with what has to change in the loaded world to reach it. Created by {@code plan}.
   */
  static final class Jump {
    int tick;
    ReplayFile file;
    StateData data;
    byte[] state;

    /**
     * Whether the world has to be left and joined again.
     */
    boolean join;
    boolean sky;

    /**
     * The columns to unload, each as {@code {x, z}}.
     */
    int[][] unload;

    /**
     * The columns to unload, each as {@code {x, z}}.
     */
    int[][] load;

    /**
     * The packets which load the missing columns.
     */
    byte[][] packets;

    /**
     * The changed blocks of the loaded columns, as packed by {@code ColumnData.pack}.
     */
    int[][] changed;
  }

  /**
   * What the session knows better than the captured state.
   */
  static final class Extra {
    final PlayerSnapshot player = new PlayerSnapshot();
    final ViewSample view = new ViewSample();
    ScreenState screen;
    byte[] window = {};
    int heldKeys;
    int[] clicks = {};
    final List<StateData.HudValue> hud = new ArrayList<>();
  }

  private static final class Point {
    byte[] state;
    ColumnTable columns;
    long bytes;
  }

  private static final class Body {
    byte[] deflated;
    int uses;
  }

  private static final int MOST = 512, QUEUE = 4000;

  private final ThreadPoolExecutor worker;
  private final ReplayFile file;

  /**
   * Only used from the client thread, through {@code failure}.
   */
  private final Problems problems;
  private volatile Throwable failure;
  private final long cap;

  /**
   * The checkpoints by tick.
   *
   * <p>Guarded by this object.
   */
  private final TreeMap<Integer, Point> points = new TreeMap<>();
  private final Map<BlobId, Body> bodies = new HashMap<>();
  private long bytes;

  /**
   * Only used by the worker thread.
   */
  private final ChunkCopy copy;
  private final Set<BlobId> inFile = new HashSet<>();
  private byte[] join;
  private boolean joined;

  Checkpoints(ReplayFile file, ChunkCopy copy, int megabytes, Problems problems) {
    this.file = file;
    this.copy = copy;
    this.problems = problems;
    cap = megabytes * 1048576L;
    worker = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
      Thread thread = new Thread(task, "Replay checkpoints");
      thread.setDaemon(true);
      thread.setPriority(Thread.NORM_PRIORITY - 1);
      return thread;
    });
    worker.allowCoreThreadTimeOut(true);
  }

  void close() {
    worker.shutdownNow();
    synchronized (this) {
      points.clear();
      bodies.clear();
      bytes = 0;
    }
  }

  /**
   * Returns the newest checkpoint at or before the tick, or -1 if there is none.
   */
  synchronized int before(int tick) {
    Integer found = points.floorKey(tick);
    return found == null ? -1 : found;
  }

  synchronized void remove(int tick) {
    drop(tick);
  }

  synchronized int count() {
    return points.size();
  }

  synchronized long size() {
    return bytes;
  }

  /**
   * Add packets the world was given, in order.
   */
  void applied(List<byte[]> packets) {
    if (packets.isEmpty()) return;
    run(() -> {
      for (byte[] packet : packets) follow(packet);
    });
    // rolling is faster than this thread, so let it catch up before memory fills with packets
    if (worker.getQueue().size() > QUEUE) finish();
  }

  /**
   * Invoked when the world on the client thread can no longer be trusted.
   */
  void forget() {
    run(() -> {
      joined = false;
      join = null;
    });
  }

  private void run(Runnable task) {
    try {
      worker.execute(() -> {
        try {
          task.run();
        } catch (Throwable t) {
          // the next jump loads everything again
          joined = false;
          failure = t;
        }
      });
    } catch (RejectedExecutionException e) {
      // the replay is closing
    }
  }

  private void finish() {
    try {
      worker.submit(() -> {}).get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException | RejectedExecutionException e) {
      // there is nothing to wait for
    }
  }

  void report() {
    Throwable t = failure;
    if (t == null) return;
    failure = null;
    problems.add(dev.replay.api.ReplayError.Code.INTERNAL, "Checkpoint", t);
  }

  private void follow(byte[] packet) {
    try {
      Adapters.wire.applyToChunks(packet, 0, packet.length, copy);
    } catch (IOException e) {
      // the copy marked everything it lost as unknown
      failure = e;
    }
    if (Adapters.capture != null) Adapters.capture.applied(packet, 0, packet.length);
  }

  /**
   * Add the state right after a tick.
   *
   * @param nearest The tick being looked at, whose checkpoint is never dropped.
   */
  void add(int tick, WorldState captured, Extra extra, int nearest) {
    run(() -> {
      if (!joined) return;
      StateData data;
      try {
        data = StateCodec.read(Adapters.capture.encodeState(captured));
      } catch (IOException e) {
        throw new IllegalStateException(e);
      }
      data.player = extra.player;
      data.view = extra.view;
      if (extra.screen != null) data.screen = extra.screen;
      data.window = extra.window;
      data.heldKeys = extra.heldKeys;
      data.clicks = extra.clicks;
      data.hud = extra.hud;
      Point point = new Point();
      point.state = StateCodec.write(data);
      point.columns = copy.table();
      Map<BlobId, byte[]> own = new HashMap<>();
      for (BlobId id : point.columns.blob) {
        if (inFile.contains(id) || own.containsKey(id)) continue;
        byte[] body = copy.deflated(id);
        if (body == null) throw new IllegalStateException("a chunk without content");
        own.put(id, body);
      }
      keep(tick, point, own, nearest);
    });
  }

  private synchronized void keep(int tick, Point point, Map<BlobId, byte[]> own, int nearest) {
    drop(tick);
    point.bytes = point.state.length + 64L * point.columns.blob.length;
    bytes += point.bytes;
    for (Map.Entry<BlobId, byte[]> e : own.entrySet()) {
      Body body = bodies.get(e.getKey());
      if (body == null) {
        body = new Body();
        body.deflated = e.getValue();
        bytes += body.deflated.length;
        bodies.put(e.getKey(), body);
      }
    }
    for (BlobId id : new HashSet<>(Arrays.asList(point.columns.blob))) {
      Body body = bodies.get(id);
      if (body != null) body.uses++;
    }
    points.put(tick, point);
    while ((bytes > cap || points.size() > MOST) && points.size() > 1) thin(nearest);
  }

  /**
   * Drop every second checkpoint, so that the whole range stays covered.
   */
  private void thin(int nearest) {
    Integer keep = points.floorKey(nearest);
    boolean drop = false;
    List<Integer> gone = new ArrayList<>();
    for (Integer tick : points.keySet()) {
      if (drop && !tick.equals(keep)) gone.add(tick);
      drop = !drop;
    }
    if (gone.isEmpty()) for (Integer tick : points.keySet()) if (!tick.equals(keep)) gone.add(tick);
    if (gone.isEmpty()) gone.add(points.firstKey());
    for (int tick : gone) drop(tick);
  }

  private void drop(int tick) {
    Point point = points.remove(tick);
    if (point == null) return;
    bytes -= point.bytes;
    for (BlobId id : new HashSet<>(Arrays.asList(point.columns.blob))) {
      Body body = bodies.get(id);
      if (body == null || --body.uses > 0) continue;
      bodies.remove(id);
      bytes -= body.deflated.length;
    }
  }

  /**
   * Plan how to reach a checkpoint, or a keyframe of the file if {@code fromFile} is set.
   *
   * <p>The caller has to apply the result.
   */
  Future<Jump> plan(int tick, boolean fromFile, boolean mustJoin) {
    return worker.submit(() -> {
      byte[] state;
      ColumnTable columns;
      if (fromFile) {
        Keyframe key = file.keyframe(tick);
        state = key.state;
        columns = key.columns;
        inFile.addAll(Arrays.asList(columns.blob));
      } else {
        Point point;
        synchronized (this) {
          point = points.get(tick);
        }
        if (point == null) throw new IOException("the checkpoint is gone");
        state = point.state;
        columns = point.columns;
      }
      return plan(tick, state, columns, mustJoin);
    });
  }

  private Jump plan(int tick, byte[] state, ColumnTable target, boolean mustJoin) throws IOException {
    Jump jump = new Jump();
    jump.tick = tick;
    jump.file = file;
    jump.state = state;
    jump.data = StateCodec.read(state);
    jump.sky = target.sky;
    if (jump.data.join == null) throw new IOException("no join packet");
    int dimension = dimension(jump.data);
    jump.join = mustJoin || !joined || !Arrays.equals(join, jump.data.join) || copy.dimension() != dimension;
    Map<Long, BlobId> loaded = new HashMap<>();
    if (!jump.join) {
      ColumnTable now = copy.table();
      for (int i = 0; i < now.blob.length; i++) loaded.put(place(now.x[i], now.z[i]), now.blob[i]);
      if (copy.unknownColumns() > 0) jump.join = true;
    }
    if (jump.join) {
      loaded.clear();
      copy.clear(dimension);
    }
    List<Integer> missing = new ArrayList<>();
    for (int i = 0; i < target.blob.length; i++)
      if (!target.blob[i].equals(loaded.remove(place(target.x[i], target.z[i])))) missing.add(i);
    jump.unload = new int[loaded.size()][];
    int n = 0;
    for (Long at : loaded.keySet()) {
      int x = (int) (at >> 32), z = (int) (long) at;
      jump.unload[n++] = new int[] {x, z};
      copy.remove(x, z);
    }
    int count = missing.size();
    jump.load = new int[count][];
    jump.packets = new byte[count][];
    jump.changed = new int[count][];
    ColumnData[] columns = new ColumnData[count];
    IntStream.range(0, count).parallel().forEach(i -> {
      int at = missing.get(i);
      try {
        columns[i] = column(target.blob[at]);
        jump.packets[i] = Adapters.wire.chunkPacket(target.x[at], target.z[at], columns[i], target.sky);
      } catch (IOException e) {
        // a damaged column stays a hole
        failure = e;
        columns[i] = null;
        jump.packets[i] = null;
      }
    });
    for (int i = 0; i < count; i++) {
      int at = missing.get(i), x = target.x[at], z = target.z[at];
      jump.load[i] = new int[] {x, z};
      jump.changed[i] = target.changed.length > at && target.changed[at] != null ? target.changed[at] : new int[0];
      if (columns[i] == null) continue;
      copy.put(x, z, columns[i].mask, columns[i].raw);
      for (int packed : jump.changed[i]) copy.edited(x, z, packed);
    }
    if (Adapters.capture != null) {
      Adapters.capture.forgetApplied();
      remember(jump.data.join);
      if (jump.data.respawn != null) remember(jump.data.respawn);
      for (byte[] packet : jump.data.packets) remember(packet);
    }
    join = jump.data.join;
    joined = true;
    return jump;
  }

  private static void remember(byte[] packet) {
    Adapters.capture.applied(packet, 0, packet.length);
  }

  private static long place(int x, int z) {
    return (long) x << 32 | z & 0xFFFFFFFFL;
  }

  private ColumnData column(BlobId id) throws IOException {
    byte[] body;
    synchronized (this) {
      Body found = bodies.get(id);
      body = found == null ? null : found.deflated;
    }
    return body == null ? file.column(id) : inflate(body);
  }

  /**
   * Unpack a column, which is its mask (4 bytes, big-endian) followed by its raw body.
   */
  private static ColumnData inflate(byte[] deflated) throws IOException {
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(deflated);
      byte[] out = new byte[1 << 17];
      int size = 0;
      while (!inflater.finished()) {
        if (size == out.length) {
          if (size >= 1 << 22) throw new IOException("a chunk is too large");
          out = Arrays.copyOf(out, size * 2);
        }
        int got = inflater.inflate(out, size, out.length - size);
        if (got == 0 && !inflater.finished() && size < out.length) throw new IOException("a chunk is cut off");
        size += got;
      }
      if (size < 4) throw new IOException("a chunk is empty");
      ColumnData column = new ColumnData();
      column.mask = (out[0] & 0xFF) << 24 | (out[1] & 0xFF) << 16 | (out[2] & 0xFF) << 8 | out[3] & 0xFF;
      column.raw = Arrays.copyOfRange(out, 4, size);
      return column;
    } catch (DataFormatException e) {
      throw new IOException(e);
    } finally {
      inflater.end();
    }
  }

  /**
   * Returns the dimension of a state.
   *
   * <p>The join and respawn packets are only read for this.
   */
  private static int dimension(StateData data) throws IOException {
    int[] found = {0};
    ChunkStore probe = new ChunkStore() {
      @Override public void put(int x, int z, int mask, byte[] raw) {}
      @Override public void remove(int x, int z) {}
      @Override public void clear(int dimension) { found[0] = dimension; }
      @Override public int dimension() { return found[0]; }
      @Override public boolean sky() { return found[0] == 0; }
      @Override public ColumnData edit(int x, int z) { return null; }
      @Override public void edited(int x, int z, int packedPosition) {}
      @Override public void unknown(int x, int z) {}
    };
    Adapters.wire.applyToChunks(data.join, 0, data.join.length, probe);
    if (data.respawn != null) Adapters.wire.applyToChunks(data.respawn, 0, data.respawn.length, probe);
    return found[0];
  }
}
