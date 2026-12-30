package dev.replay.format;

import dev.replay.adapter.BlobId;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps segments in memory, each with a keyframe, its log blocks and pictures. Column bodies are shared between them.
 */
final class RingStore implements Ring {
  /**
   * The ticks kept before a clip for particles and swings that began earlier, and after it so its last tick is
   * complete.
   */
  private static final int LEAD = 40, TAIL = 20;

  private static final class Block {
    int first, last, raw;
    byte[] data;
  }

  private static final class Picture {
    int tick, width, height;
    byte[] jpeg;
  }

  private static final class Segment {
    int tick, raw;
    byte[] keyframe;
    BlobId[] ids;
    List<Block> blocks = new ArrayList<>();
    List<Picture> pictures = new ArrayList<>();
    long bytes;
  }

  private static final class Body {
    byte[] data;
    int raw, users;
  }

  private final ArrayDeque<Segment> segments = new ArrayDeque<>();
  private final Map<BlobId, Body> bodies = new HashMap<>();
  private int wanted = 2400, last;
  private long cap = 48L << 20, bytes;

  /**
   * The range for the game thread, which reads it every tick and must never wait for the worker.
   */
  private volatile int firstShown = -1, lastShown = -1;
  private volatile long bytesShown;

  @Override
  public synchronized void limits(int wantedTicks, long capBytes) {
    wanted = wantedTicks;
    cap = capBytes;
    trim();
  }

  @Override
  public void keyframe(int tick, byte[] state, ColumnTable columns, ColumnSource source) {
    // packing takes milliseconds, so do it before locking
    Segment segment = new Segment();
    byte[] payload = KeyframeCodec.write(state, columns);
    segment.tick = tick;
    segment.raw = payload.length;
    segment.keyframe = Format.deflate(payload, payload.length, 3);
    segment.ids = columns.blob;
    segment.bytes = segment.keyframe.length;
    Map<BlobId, Body> packed = new HashMap<>();
    for (BlobId id : segment.ids) if (!packed.containsKey(id) && !has(id)) packed.put(id, body(id, source));
    add(segment, packed, source);
  }

  private synchronized boolean has(BlobId id) {
    return bodies.containsKey(id);
  }

  private static Body body(BlobId id, ColumnSource source) {
    Body body = new Body();
    body.data = source.deflated(id);
    body.raw = source.rawLength(id);
    return body;
  }

  private synchronized void add(Segment segment, Map<BlobId, Body> packed, ColumnSource source) {
    for (BlobId id : segment.ids) {
      Body body = bodies.get(id);
      if (body == null) {
        body = packed.get(id);
        // the ring was cleared in the meantime
        if (body == null) body = body(id, source);
        if (body.data == null) continue;
        bodies.put(id, body);
        bytes += body.data.length;
      }
      body.users++;
    }
    bytes += segment.bytes;
    segments.addLast(segment);
    last = segment.tick;
    trim();
  }

  @Override
  public synchronized void block(int firstTick, int lastTick, byte[] deflated, int rawLength) {
    last = Math.max(last, lastTick);
    // this is useless without a keyframe
    if (segments.isEmpty()) return;
    Block block = new Block();
    block.first = firstTick;
    block.last = lastTick;
    block.raw = rawLength;
    block.data = deflated;
    segments.getLast().blocks.add(block);
    segments.getLast().bytes += deflated.length;
    bytes += deflated.length;
    trim();
  }

  @Override
  public synchronized void thumbnail(int tick, int w, int h, byte[] jpeg) {
    if (segments.isEmpty()) return;
    Picture picture = new Picture();
    picture.tick = tick;
    picture.width = w;
    picture.height = h;
    picture.jpeg = jpeg;
    segments.getLast().pictures.add(picture);
    segments.getLast().bytes += jpeg.length;
    bytes += jpeg.length;
    show();
  }

  private void trim() {
    while (segments.size() > 2) {
      Segment second = null;
      int n = 0;
      for (Segment s : segments) if (n++ == 1) second = s;
      if (bytes <= cap && second.tick > last - wanted) break;
      drop(segments.removeFirst());
    }
    show();
  }

  private void show() {
    firstShown = segments.isEmpty() ? -1 : segments.getFirst().tick;
    lastShown = segments.isEmpty() ? -1 : last;
    bytesShown = bytes;
  }

  private void drop(Segment segment) {
    bytes -= segment.bytes;
    for (BlobId id : segment.ids) {
      Body body = bodies.get(id);
      if (body == null || --body.users > 0) continue;
      bodies.remove(id);
      bytes -= body.data.length;
    }
  }

  @Override
  public int firstTick() {
    return firstShown;
  }

  @Override
  public int lastTick() {
    return lastShown;
  }

  @Override
  public long bytes() {
    return bytesShown;
  }

  @Override
  public synchronized void clear() {
    while (!segments.isEmpty()) drop(segments.removeFirst());
    show();
  }

  @Override
  public synchronized ClipCut cut(int from, int to) {
    if (segments.isEmpty() || from < segments.getFirst().tick) return null;
    Cut cut = new Cut();
    for (Segment s : segments) {
      if (s.tick > to) break;
      if (s.tick <= from - LEAD) cut.segments.clear();
      Segment copy = new Segment();
      copy.tick = s.tick;
      copy.raw = s.raw;
      copy.keyframe = s.keyframe;
      copy.ids = s.ids;
      copy.pictures.addAll(s.pictures);
      for (Block b : s.blocks) if (b.first <= to + TAIL) copy.blocks.add(b);
      cut.segments.add(copy);
    }
    for (Segment s : cut.segments) for (BlobId id : s.ids) if (bodies.containsKey(id)) cut.bodies.put(id, bodies.get(id));
    return cut;
  }

  /**
   * Keeps its own references to the arrays, so the ring can drop its segments in the meantime.
   */
  private static final class Cut implements ClipCut, ColumnSource {
    private List<Segment> segments = new ArrayList<>();
    private Map<BlobId, Body> bodies = new HashMap<>();

    @Override
    public byte[] deflated(BlobId id) {
      Body body = bodies.get(id);
      return body == null ? null : body.data;
    }

    @Override
    public int rawLength(BlobId id) {
      Body body = bodies.get(id);
      return body == null ? 0 : body.raw;
    }

    @Override
    public void write(File file, FileInfo info) throws IOException {
      Path next = file.toPath().resolveSibling(file.getName() + ".tmp");
      Files.deleteIfExists(next);
      int start = info.startTick;
      // the scan begins with the lead-in
      info.startTick = segments.get(0).tick;
      ReplayWriter out = ReplayWriter.create(next.toFile(), info);
      info.startTick = start;
      try {
        for (Segment s : segments) {
          out.keyframe(s.tick, s.keyframe, s.raw, s.ids, this);
          for (Picture p : s.pictures) out.thumbnail(p.tick, p.width, p.height, p.jpeg);
          for (Block b : s.blocks) out.block(b.first, b.last, b.data, b.raw);
        }
        if (out.problem() != null) throw out.problem();
        out.finish(info);
        SafeFiles.move(next, file.toPath());
      } catch (IOException | RuntimeException e) {
        out.delete();
        throw e;
      }
    }

    @Override
    public void close() {
      segments = new ArrayList<>();
      bodies = new HashMap<>();
    }
  }
}
