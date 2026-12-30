package dev.replay.record;

import dev.replay.adapter.BlobId;
import dev.replay.format.ColumnSource;
import dev.replay.format.ColumnTable;
import dev.replay.format.FileInfo;
import dev.replay.format.LogType;
import dev.replay.format.LogWriter;
import dev.replay.format.RecordingFile;
import dev.replay.format.SegmentStore;
import dev.replay.format.Storage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * The file of a running recording.
 *
 * <p>Its ticks count from 0 and leave out pauses and the time between two servers. Called by the recorder's worker and
 * written by the file thread.
 */
final class TakeFile implements SegmentStore {
  private static final int START = 0, STOP = 1, PAUSE = 2, RESUME = 3;
  private static final long DISK_CHECK = 10_000_000_000L;

  private final FileThread thread;
  private final LogWriter small;
  private final Set<BlobId> sent = new HashSet<>();
  private int offset, last = -1;
  private boolean open, wanted = true, resumed;

  /**
   * Invoked on the file thread when a recording was written.
   */
  private RecordingFile out;
  private File file;
  private long checked = System.nanoTime();
  private volatile IOException problem;
  private volatile long bytes, free = Long.MAX_VALUE;

  /**
   * What the next keyframe needs from the columns of the ring, kept until it is written.
   */
  private static final class Bodies implements ColumnSource {
    final Map<BlobId, byte[]> data = new HashMap<>();
    final Map<BlobId, Integer> raw = new HashMap<>();

    @Override
    public byte[] deflated(BlobId id) {
      return data.get(id);
    }

    @Override
    public int rawLength(BlobId id) {
      return raw.getOrDefault(id, 0);
    }
  }

  private interface Work {
    void run() throws IOException;
  }

  TakeFile(FileThread thread, Storage storage, Callable<File> name, FileInfo info) {
    this.thread = thread;
    small = storage.log(this);
    write(0, () -> {
      try {
        file = name.call();
        free = Disk.free.applyAsLong(file.getParentFile());
        out = storage.create(file, info);
      } catch (IOException e) {
        throw e;
      } catch (Exception e) {
        throw new IOException(e);
      }
    });
  }

  private void write(long size, Work work) {
    if (!thread.run(size, () -> {
      if (problem != null) return;
      try {
        work.run();
        if (out.problem() != null) throw out.problem();
        bytes = out.bytes();
        if (System.nanoTime() - checked > DISK_CHECK) {
          checked = System.nanoTime();
          free = Disk.free.applyAsLong(file.getParentFile());
        }
      } catch (IOException | RuntimeException e) {
        problem = e instanceof IOException ? (IOException) e : new IOException(e);
      }
    })) problem = new IOException("The disk is too slow");
  }

  IOException problem() {
    return problem;
  }

  long bytes() {
    return bytes;
  }

  long free() {
    return free;
  }

  @Override
  public void keyframe(int tick, byte[] state, ColumnTable columns, ColumnSource source) {
    if (!open && !wanted) return;
    boolean begins = !open;
    if (begins) offset = tick - (last + 1);
    Bodies bodies = new Bodies();
    long size = state.length;
    for (BlobId id : columns.blob) {
      if (!sent.add(id)) continue;
      byte[] body = source.deflated(id);
      if (body == null) continue;
      bodies.data.put(id, body);
      bodies.raw.put(id, source.rawLength(id));
      size += body.length;
    }
    boolean first = last < 0;
    int at = last = tick - offset;
    write(size, () -> out.keyframe(at, state, columns, bodies));
    if (!begins) return;
    open = true;
    wanted = false;
    if (first) mark(START);
    else if (resumed) mark(RESUME);
    resumed = false;
  }

  @Override
  public void block(int firstTick, int lastTick, byte[] deflated, int rawLength) {
    if (!open) return;
    int from = firstTick - offset, to = lastTick - offset;
    last = Math.max(last, to);
    write(deflated.length, () -> out.block(from, to, deflated, rawLength));
  }

  @Override
  public void thumbnail(int tick, int w, int h, byte[] jpeg) {
    if (open && tick >= offset) write(jpeg.length, () -> out.thumbnail(tick - offset, w, h, jpeg));
  }

  private void mark(int take) {
    small.at(last + offset);
    small.entry(LogType.TAKE, new byte[] {(byte) take}, 0, 1);
    small.flush();
  }

  private void end() {
    small.at(last + offset);
    small.entry(LogType.BREAK, new byte[0], 0, 0);
    small.flush();
    open = false;
  }

  /**
   * Pause the recording.
   *
   * <p>The log up to here was already handed over.
   */
  void pause() {
    if (open) {
      mark(PAUSE);
      end();
    }
    wanted = false;
  }

  /**
   * Resume with the next keyframe.
   */
  void resume() {
    if (open) return;
    wanted = resumed = true;
  }

  /**
   * Invoked when the connection ended.
   *
   * <p>The recording resumes with the first keyframe of the next one.
   */
  void interrupted() {
    if (!open) return;
    end();
    wanted = true;
  }

  /**
   * End the recording.
   *
   * @param done Invoked on the file thread with the file, or null if there is nothing in it.
   */
  void finish(FileInfo info, java.util.function.Consumer<File> done) {
    if (open) mark(STOP);
    open = wanted = false;
    boolean empty = last < 0;
    info.startTick = 0;
    info.endTick = Math.max(0, last);
    thread.run(() -> {
      File finished = null;
      try {
        if (out != null && empty) {
          out.delete();
        } else if (out != null) {
          if (problem == null) problem = out.problem();
          out.finish(info);
          finished = file;
        }
      } catch (IOException e) {
        if (problem == null) problem = e;
        // the reader copes with a missing end
        finished = file;
      }
      done.accept(finished);
    });
  }

  void delete() {
    open = wanted = false;
    thread.run(() -> {
      if (out != null) out.delete();
    });
  }
}
