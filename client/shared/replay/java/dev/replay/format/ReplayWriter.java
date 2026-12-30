package dev.replay.format;

import dev.replay.adapter.BlobId;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes a file from front to back.
 *
 * <p>Must be used from one thread, except for {@code bytes} and {@code problem}.
 */
final class ReplayWriter implements RecordingFile {
  private static final int BLOBS_IN_CHUNK = 8 << 20;

  private final File file;
  private final FileChannel out;
  private final LogScan scan;
  private final FileIndex index = new FileIndex();
  private final Map<BlobId, FileIndex.Blob> blobs = new HashMap<>();
  private volatile long position;
  private volatile IOException problem;
  private int serial;
  private boolean closed;

  static ReplayWriter create(File file, FileInfo info) throws IOException {
    Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
    return new ReplayWriter(file, info, FileChannel.open(file.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE));
  }

  ReplayWriter(File file, FileInfo info, FileChannel out) throws IOException {
    this.file = file;
    this.out = out;
    Format.lock(out);
    scan = new LogScan(info.startTick);
    try {
      write(new ByteWriter(Format.START).bytes(Format.MAGIC, 0, 8).u16(Format.MAJOR).u16(Format.MINOR).toByteArray());
      byte[] meta = MetaCodec.write(info, false);
      chunk(Format.META, 0, meta, meta.length, info.startTick, info.startTick);
    } catch (IOException e) {
      out.close();
      Files.deleteIfExists(file.toPath());
      throw e;
    }
  }

  private void write(byte[]... parts) throws IOException {
    long at = position;
    for (byte[] part : parts) {
      ByteBuffer data = ByteBuffer.wrap(part);
      while (data.hasRemaining()) {
        int n = out.write(data);
        if (n == 0) throw new IOException("There is not enough space on the disk");
        at += n;
      }
    }
    position = at;
  }

  private void chunk(int type, int flags, byte[] stored, int raw, int first, int last) throws IOException {
    index.add(type, false, position, first, last);
    write(Format.header(type, flags, serial, stored, stored.length, raw, first, last), stored);
    serial = Format.next(serial, type);
  }

  private interface Work {
    void run() throws IOException;
  }

  /**
   * Run some work. The first failure ends the recording and cuts the file back to its last whole chunk.
   */
  private void guarded(Work work) {
    if (problem != null || closed) return;
    long before = position;
    int serialBefore = serial;
    int chunks = index.size();
    try {
      work.run();
    } catch (IOException e) {
      problem = e;
      index.cut(chunks);
      position = before;
      serial = serialBefore;
      blobs.values().removeIf(blob -> blob.chunk >= chunks);
      try {
        out.truncate(before);
      } catch (IOException ignored) {
        // the reader can handle half a chunk at the end
      }
    }
  }

  @Override
  public void keyframe(int tick, byte[] state, ColumnTable columns, ColumnSource source) {
    byte[] payload = KeyframeCodec.write(state, columns);
    keyframe(tick, Format.deflate(payload, payload.length, 3), payload.length, columns.blob, source);
  }

  void keyframe(int tick, byte[] deflated, int raw, BlobId[] ids, ColumnSource source) {
    guarded(() -> {
      blobs(tick, ids, source);
      chunk(Format.KEYFRAME, Format.DEFLATED, deflated, raw, tick, tick);
      scan.keyframe(tick);
      out.force(false);
    });
  }

  private void blobs(int tick, BlobId[] ids, ColumnSource source) throws IOException {
    List<BlobId> missing = new ArrayList<>();
    int size = 0;
    for (BlobId id : ids) {
      if (blobs.containsKey(id)) continue;
      byte[] body = source.deflated(id);
      if (body == null) continue;
      // two columns can have the same body
      blobs.put(id, new FileIndex.Blob());
      missing.add(id);
      size += body.length + 26;
      if (size < BLOBS_IN_CHUNK) continue;
      blobChunk(tick, missing, source);
      missing.clear();
      size = 0;
    }
    if (!missing.isEmpty()) blobChunk(tick, missing, source);
  }

  private void blobChunk(int tick, List<BlobId> ids, ColumnSource source) throws IOException {
    ByteWriter payload = new ByteWriter(64 * 1024).varint(ids.size());
    for (BlobId id : ids) {
      byte[] body = source.deflated(id);
      FileIndex.Blob blob = blobs.get(id);
      payload.i64(id.high).i64(id.low).varint(blob.raw = source.rawLength(id)).varint(blob.length = body.length);
      blob.chunk = index.size();
      blob.position = payload.size;
      payload.bytes(body, 0, body.length);
    }
    chunk(Format.BLOBS, 0, payload.toByteArray(), payload.size, tick, tick);
  }

  @Override
  public void block(int firstTick, int lastTick, byte[] deflated, int rawLength) {
    guarded(() -> {
      chunk(Format.LOG, Format.DEFLATED, deflated, rawLength, firstTick, lastTick);
      scan.block(Format.inflate(deflated, 0, deflated.length, rawLength), firstTick);
    });
  }

  @Override
  public void thumbnail(int tick, int w, int h, byte[] jpeg) {
    byte[] payload = new ByteWriter(jpeg.length + 12).i32(tick).varint(w).varint(h).bytes(jpeg, 0, jpeg.length).toByteArray();
    guarded(() -> chunk(Format.THUMBNAIL, 0, payload, payload.length, tick, tick));
  }

  @Override
  public long bytes() {
    return position;
  }

  @Override
  public IOException problem() {
    return problem;
  }

  @Override
  public void finish(FileInfo info) throws IOException {
    if (closed) return;
    closed = true;
    info.endTick = Math.max(info.startTick, Math.min(info.endTick, scan.last));
    scan.finish(info);
    info.keyframes = index.keyframes();
    try {
      writeEnd(this::chunk, index, blobs, info);
      long at = index.offset(index.size() - 1);
      write(new ByteWriter(Format.TRAILER).i64(at).bytes(Format.END, 0, 8).toByteArray());
      out.force(true);
    } finally {
      out.close();
    }
  }

  interface ChunkSink {
    void chunk(int type, int flags, byte[] stored, int raw, int first, int last) throws IOException;
  }

  static void writeEnd(ChunkSink out, FileIndex index, Map<BlobId, FileIndex.Blob> blobs, FileInfo info) throws IOException {
    byte[] meta = MetaCodec.write(info, true);
    out.chunk(Format.META, 0, meta, meta.length, info.startTick, info.endTick);
    byte[] payload = index.write(blobs, info);
    out.chunk(Format.INDEX, Format.DEFLATED, Format.deflate(payload, payload.length, 6), payload.length, info.startTick, info.endTick);
  }

  @Override
  public void delete() {
    closed = true;
    try {
      out.close();
      Files.deleteIfExists(file.toPath());
    } catch (IOException e) {
      if (problem == null) problem = e;
    }
  }
}
