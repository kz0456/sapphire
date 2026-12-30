package dev.replay.record;

import dev.replay.api.LibraryItem;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.ClipCut;
import dev.replay.format.FileInfo;
import dev.replay.library.LibraryIntake;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The clips which wait for their last ticks, and the ones being written.
 *
 * <p>Must be used from the client thread unless stated otherwise.
 */
final class ClipSaver {
  /**
   * How long a clip goes on after the key, and how much is kept behind its end to let it play to the last frame.
   */
  private static final int AFTER = 8, TAIL = 20;

  /**
   * The time within which a second press doubles the length of the clip.
   */
  private static final int DOUBLE = 8;

  private static final class Request {
    int from, to;
  }

  private final EngineContext context;
  private final FileThread thread;
  private final List<Request> waiting = new ArrayList<>();
  private final AtomicInteger writing = new AtomicInteger();
  private Request pressed;
  private int pressedAt, pressedLength;

  ClipSaver(EngineContext context, FileThread thread) {
    this.context = context;
    this.thread = thread;
  }

  int waiting() {
    return waiting.size() + writing.get();
  }

  /**
   * Invoked when the clip key is pressed.
   */
  void press(int now, int length) {
    if (pressed != null && now - pressedAt <= DOUBLE && waiting.contains(pressed)) {
      pressed.from = Math.min(pressed.from, now - 2 * pressedLength);
      // otherwise it has joined a longer one
      if (pressed.to == pressedAt + AFTER) pressed.to = now;
      merge(pressed);
      // a third press starts over
      pressed = null;
      return;
    }
    pressed = add(now - length, now + AFTER);
    pressedAt = now;
    pressedLength = length;
  }

  private Request add(int from, int to) {
    Request request = new Request();
    request.from = from;
    request.to = to;
    waiting.add(request);
    merge(request);
    return request;
  }

  void save(int from, int to) {
    add(from, to);
  }

  /**
   * Merge a request with one it overlaps, so that both become one file.
   */
  private void merge(Request request) {
    for (int i = waiting.size() - 1; i >= 0; i--) {
      Request other = waiting.get(i);
      if (other == request || other.from > request.to || other.to < request.from) continue;
      request.from = Math.min(request.from, other.from);
      request.to = Math.max(request.to, other.to);
      waiting.remove(i);
    }
  }

  /**
   * Cut the clips that are complete.
   *
   * @param all Whether to cut every clip, because nothing more arrives.
   */
  void tick(int now, boolean all, Recorder recorder) {
    for (int i = waiting.size() - 1; i >= 0; i--) {
      Request request = waiting.get(i);
      if (!all && now < request.to + TAIL) continue;
      waiting.remove(i);
      request.to = Math.min(request.to, now);
      FileInfo info = recorder.describe();
      Worker worker = recorder.worker();
      writing.incrementAndGet();
      recorder.call(() -> cut(worker, request, info));
    }
    if (all) pressed = null;
  }

  /**
   * Write a clip.
   *
   * <p>Must be called on the worker thread.
   */
  private void cut(Worker worker, Request request, FileInfo info) {
    worker.flush();
    int from = Math.max(request.from, worker.ring.firstTick());
    ClipCut cut = worker.ring.firstTick() < 0 || request.to <= from ? null : worker.ring.cut(from, request.to);
    if (cut == null) {
      failed(ReplayError.of(ReplayError.Code.NOTHING_BUFFERED));
      return;
    }
    info.startTick = from;
    info.endTick = request.to;
    thread.run(() -> {
      try (ClipCut open = cut) {
        LibraryIntake library = context.find(LibraryIntake.class);
        File file = library.newFile(LibraryItem.Kind.CLIP);
        long free = Disk.free.applyAsLong(file.getParentFile());
        if (free < Disk.STOP) {
          failed(new ReplayError(ReplayError.Code.DISK_FULL, "", free));
          return;
        }
        open.write(file, info);
        LibraryItem item = library.added(file);
        writing.decrementAndGet();
        context.events().clipSaved(item);
      } catch (IOException | RuntimeException e) {
        EngineImpl.LOG.error("A clip was not saved", e);
        failed(Disk.error(e, Long.MAX_VALUE));
      }
    });
  }

  private void failed(ReplayError why) {
    writing.decrementAndGet();
    context.events().clipFailed(why);
  }
}
