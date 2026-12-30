package dev.replay.play;

import dev.replay.adapter.Adapters;
import dev.replay.api.Clip;
import dev.replay.api.Library;
import dev.replay.api.Project;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceId;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.FileInfo;
import dev.replay.format.FormatException;
import dev.replay.format.ReplayFile;
import dev.replay.format.Storage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The files of the open project.
 *
 * <p>Opened on the files thread and used on the client thread.
 */
final class Sources {
  private static final class Entry {
    ReplayFile file;
    ReplayError error;
  }

  private final EngineContext context;

  /**
   * The checkpoints by tick.
   *
   * <p>Guarded by this object.
   */
  private final Map<SourceId, Entry> entries = new HashMap<>();
  private boolean closed;

  Sources(EngineContext context) {
    this.context = context;
  }

  /**
   * Open the files which are not open yet.
   *
   * <p>A file that failed before is tried again.
   */
  void load(Project project) {
    for (Clip clip : project.clips) {
      SourceId id = clip.source;
      Library library = context.find(Library.class);
      File at = library == null ? null : library.file(id);
      Entry entry = new Entry();
      synchronized (this) {
        Entry old = entries.get(id);
        if (closed || old != null && (old.error == null || at == null)) continue;
        entries.put(id, entry);
        if (at == null) entry.error = ReplayError.of(ReplayError.Code.FILE_MISSING);
      }
      if (at != null) context.files().execute(() -> open(at, entry));
    }
  }

  private void open(File at, Entry entry) {
    synchronized (this) {
      if (closed) return;
    }
    ReplayFile file = null;
    ReplayError error = null;
    try {
      file = context.find(Storage.class).open(at);
      error = refusal(file.info());
    } catch (IOException e) {
      error = FormatException.error(e);
    } catch (RuntimeException | LinkageError e) {
      error = ReplayError.of(ReplayError.Code.FILE_DAMAGED, e);
    }
    synchronized (this) {
      if (error == null && !closed) {
        entry.file = file;
        return;
      }
      entry.error = error;
    }
    if (error != null) EngineImpl.LOG.warn("{} cannot be played: {} {}", at, error.code, error.detail);
    close(file);
  }

  private static ReplayError refusal(FileInfo info) {
    if (Adapters.wire != null && info.protocol != Adapters.wire.protocol())
      return new ReplayError(ReplayError.Code.WRONG_VERSION, info.gameVersion, info.protocol);
    if (info.keyframes.length == 0 || info.endTick <= info.startTick) return ReplayError.of(ReplayError.Code.FILE_EMPTY);
    return null;
  }

  synchronized boolean loading(SourceId id) {
    Entry entry = entries.get(id);
    return entry != null && entry.file == null && entry.error == null;
  }

  synchronized boolean loading() {
    for (Entry entry : entries.values()) if (entry.file == null && entry.error == null) return true;
    return false;
  }

  /**
   * Returns an open file, or null if it is not available.
   */
  synchronized ReplayFile file(SourceId id) {
    Entry entry = entries.get(id);
    return entry == null ? null : entry.file;
  }

  synchronized ReplayError error(SourceId id) {
    Entry entry = entries.get(id);
    return entry == null ? null : entry.error;
  }

  /**
   * Returns why nothing can be played, or null if something can.
   */
  synchronized ReplayError nothing() {
    ReplayError first = ReplayError.of(ReplayError.Code.PROJECT_EMPTY);
    for (Entry entry : entries.values()) {
      if (entry.file != null) return null;
      first = entry.error;
    }
    return first;
  }

  /**
   * Stop using a file that turned out to be unusable.
   */
  void refuse(SourceId id, ReplayError why) {
    ReplayFile file;
    synchronized (this) {
      Entry entry = entries.get(id);
      if (entry == null) return;
      file = entry.file;
      entry.file = null;
      entry.error = why;
    }
    close(file);
  }

  void close() {
    Map<SourceId, Entry> all;
    synchronized (this) {
      closed = true;
      all = new HashMap<>(entries);
      entries.clear();
    }
    for (Entry entry : all.values()) close(entry.file);
  }

  private static void close(ReplayFile file) {
    if (file == null) return;
    try {
      file.close();
    } catch (IOException e) {
      EngineImpl.LOG.warn("Closing a replay file", e);
    }
  }
}
