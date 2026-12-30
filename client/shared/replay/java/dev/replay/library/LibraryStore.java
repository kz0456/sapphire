package dev.replay.library;

import dev.replay.api.Job;
import dev.replay.api.Library;
import dev.replay.api.LibraryItem;
import dev.replay.api.LibraryItem.Health;
import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import dev.replay.format.FormatException;
import dev.replay.format.ReplayReader;
import dev.replay.format.SafeFiles;
import dev.replay.project.ProjectStore;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The recordings and clips on disk.
 *
 * <p>The list is kept in memory. Files are only touched on the files thread.
 */
public final class LibraryStore implements Library, LibraryIntake {
  private static final int KEPT_DETAILS = 32;

  private final EngineContext context;
  private final LibraryState state;
  private final LibraryFolders folders;
  private final Bin bin;
  private final int protocol;
  private final Map<SourceId, Known> known = new HashMap<>();

  /**
   * The names given to files that are not finished yet.
   */
  private final Set<String> writing = new HashSet<>();
  private final Map<SourceId, SourceDetails> details = new LinkedHashMap<SourceId, SourceDetails>(16, 0.75F, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<SourceId, SourceDetails> eldest) {
      return size() > KEPT_DETAILS;
    }
  };
  private volatile List<LibraryItem> items = Collections.emptyList();
  private WorkJob<Void> refreshing;
  private ProjectStore projects;
  private PictureCache pictures;

  private static final class Known {
    LibraryItem item;
    Path file;
    long size, changed;
  }

  public LibraryStore(EngineContext context, LibraryState state, Bin bin, int protocol) {
    this.context = context;
    this.state = state;
    this.bin = bin;
    this.protocol = protocol;
    folders = new LibraryFolders(context);
  }

  void connect(ProjectStore projects, PictureCache pictures) {
    this.projects = projects;
    this.pictures = pictures;
  }

  /**
   * Returns the file of an item, or null if it does not exist.
   *
   * <p>Must be called on the files thread. Also works before the first scan.
   */
  File locate(SourceId id) {
    return folders.find(id);
  }

  @Override
  public List<LibraryItem> items() {
    return items;
  }

  @Override
  public synchronized Job<Void> refresh() {
    if (refreshing != null) return refreshing;
    WorkJob<Void> job = refreshing = context.job();
    projects.refresh();
    context.files().execute(() -> {
      try {
        scan(job);
        limit(null);
        job.done(null);
      } catch (IOException | RuntimeException e) {
        job.fail(FormatException.error(e));
      } finally {
        synchronized (this) {
          refreshing = null;
        }
      }
    });
    return job;
  }

  private void scan(WorkJob<Void> job) throws IOException {
    folders.restore();
    folders.dropLeftovers();
    Map<SourceId, Path> found = new LinkedHashMap<>();
    Map<SourceId, Kind> kinds = new HashMap<>();
    for (Kind kind : Kind.values()) {
      for (Path file : folders.files(kind)) {
        SourceId id = new SourceId(file.getFileName().toString());
        if (found.containsKey(id)) {
          if (!Files.isSameFile(found.get(id), file)) EngineImpl.LOG.warn("Two recordings are named {}, showing {}", id, found.get(id));
          continue;
        }
        found.put(id, file);
        kinds.put(id, kind);
      }
    }
    int done = 0;
    for (Map.Entry<SourceId, Path> e : found.entrySet()) {
      try {
        look(kinds.get(e.getKey()), e.getValue());
      } catch (java.nio.file.NoSuchFileException gone) {
      } catch (IOException | RuntimeException problem) {
        EngineImpl.LOG.warn("Cannot read {}: {}", e.getValue(), problem.toString());
      }
      job.progress(++done / (double) found.size());
    }
    state.reread();
    synchronized (this) {
      for (Known k : known.values()) k.item = k.item.withName(state.name(k.item.id)).withFavourite(state.favourite(k.item.id));
      known.keySet().removeIf(id -> !found.containsKey(id) && !Files.exists(known.get(id).file));
      known.keySet().removeIf(id -> !known.get(id).file.getParent().equals(folders.folder(known.get(id).item.kind).toPath()));
    }
    publish();
  }

  /**
   * Read the file, unless it is the same as last time.
   */
  private Known look(Kind kind, Path file) throws IOException {
    SourceId id = new SourceId(file.getFileName().toString());
    long size = Files.size(file), changed = Files.getLastModifiedTime(file).toMillis();
    synchronized (this) {
      if (writing.contains(id.value)) return null;
      Known same = known.get(id);
      if (same != null && same.size == size && same.changed == changed && same.file.equals(file)) return same;
    }
    LibraryItem item = new ItemReader(protocol).read(kind, file);
    synchronized (this) {
      details.remove(id);
      pictures.forget(id);
      if (item == null) {
        known.remove(id);
        return null;
      }
      Known next = new Known();
      next.item = item.withName(state.name(id)).withFavourite(state.favourite(id));
      next.file = file;
      next.size = size;
      next.changed = changed;
      known.put(id, next);
      return next;
    }
  }

  private void publish() {
    synchronized (this) {
      List<LibraryItem> next = new ArrayList<>();
      for (Known k : known.values()) next.add(k.item);
      next.sort((a, b) -> a.createdMillis == b.createdMillis ? b.id.value.compareTo(a.id.value) : Long.compare(b.createdMillis, a.createdMillis));
      items = Collections.unmodifiableList(next);
    }
    context.events().libraryChanged();
  }

  @Override
  public synchronized LibraryItem find(SourceId id) {
    Known k = known.get(id);
    return k == null ? null : k.item;
  }

  @Override
  public synchronized File file(SourceId id) {
    Known k = known.get(id);
    return k == null ? null : k.file.toFile();
  }

  @Override
  public Job<SourceDetails> details(SourceId id) {
    LibraryItem item;
    Path file;
    synchronized (this) {
      Known k = known.get(id);
      if (k == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
      item = k.item;
      file = k.file;
      SourceDetails kept = details.get(id);
      if (kept != null) {
        WorkJob<SourceDetails> job = context.job();
        job.done(new SourceDetails(item, kept.highlights, kept.takes, kept.screens, kept.damaged, kept.activity, kept.recordedWidth, kept.recordedHeight));
        return job;
      }
    }
    if (!item.playable()) return context.failed(new ReplayError(reason(item.health), item.gameVersion, 0));
    return job(() -> {
      SourceDetails read = ItemReader.details(item, file);
      synchronized (this) {
        if (known.containsKey(id)) details.put(id, read);
      }
      return read;
    });
  }

  private static ReplayError.Code reason(Health health) {
    return health == Health.WRONG_VERSION ? ReplayError.Code.WRONG_VERSION
        : health == Health.NEWER_FORMAT ? ReplayError.Code.NEWER_FORMAT : ReplayError.Code.FILE_DAMAGED;
  }

  private interface Work<T> {
    T run() throws IOException;
  }

  private <T> Job<T> job(Work<T> work) {
    WorkJob<T> job = context.job();
    context.files().execute(() -> {
      try {
        job.done(work.run());
      } catch (IOException | RuntimeException e) {
        job.fail(FormatException.error(e));
      }
    });
    return job;
  }

  @Override
  public ReplayError rename(SourceId id, String name) {
    synchronized (this) {
      Known k = known.get(id);
      if (k == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
      k.item = k.item.withName(name == null ? "" : name.trim());
      state.name(id, k.item.name);
    }
    publish();
    return null;
  }

  @Override
  public void favourite(SourceId id, boolean on) {
    synchronized (this) {
      Known k = known.get(id);
      if (k == null) return;
      k.item = k.item.withFavourite(on);
      state.favourite(id, on);
    }
    publish();
  }

  @Override
  public List<String> usedBy(SourceId id) {
    return projects.using(id);
  }

  @Override
  public Job<Void> delete(Collection<SourceId> ids, boolean forGood) {
    List<SourceId> gone = new ArrayList<>(ids);
    WorkJob<Void> job = context.job();
    context.files().execute(() -> {
      IOException problem = null;
      int done = 0;
      for (SourceId id : gone) {
        try {
          delete(id, forGood);
        } catch (IOException e) {
          EngineImpl.LOG.warn("{} was not deleted: {}", id, e.toString());
          if (problem == null || !(e instanceof FormatException)) problem = e;
        }
        job.progress(++done / (double) gone.size());
      }
      publish();
      if (problem != null) job.fail(FormatException.error(problem));
      else job.done(null);
    });
    return job;
  }

  /**
   * Delete a recording or clip.
   *
   * <p>The damaged originals of a repaired file are deleted too, or the next scan would bring one back.
   */
  private void delete(SourceId id, boolean forGood) throws IOException {
    File file = folders.find(id);
    if (file != null) {
      List<Path> all = folders.kept(file.toPath());
      all.add(file.toPath());
      for (Path one : all) {
        if (forGood) Files.deleteIfExists(one);
        else bin.delete(one);
      }
    }
    synchronized (this) {
      known.remove(id);
      details.remove(id);
      pictures.forget(id);
    }
    state.forget(id);
  }

  @Override
  public Job<LibraryItem> repair(SourceId id) {
    return job(() -> {
      File file = folders.find(id);
      if (file == null) throw new FormatException(ReplayError.Code.FILE_MISSING, id.value, 0);
      Path old = file.toPath(), next = old.resolveSibling(id.value + ".tmp");
      try {
        try (ReplayReader reader = new ReplayReader(file)) {
          if (reader.inUse()) throw new FormatException(ReplayError.Code.IN_USE, id.value, 0);
          reader.repair(next.toFile());
        }
        try (ReplayReader reader = new ReplayReader(next.toFile())) {
          if (reader.info().endTick <= reader.info().startTick || reader.keyframeAtOrBefore(Integer.MAX_VALUE) < 0)
            throw new FormatException(ReplayError.Code.FILE_DAMAGED, "nothing in it can be played", 0);
        }
        Path kept = old.resolveSibling(id.value + LibraryFolders.KEPT);
        for (int i = 2; Files.exists(kept); i++) kept = old.resolveSibling(id.value + LibraryFolders.KEPT + i);
        SafeFiles.move(old, kept);
        // after a crash between the two, the scan puts the original back
        SafeFiles.move(next, old);
      } finally {
        Files.deleteIfExists(next);
      }
      Kind kind = old.getParent().equals(folders.folder(Kind.CLIP).toPath()) ? Kind.CLIP : Kind.RECORDING;
      Known fixed = look(kind, old);
      publish();
      if (fixed == null) throw new FormatException(ReplayError.Code.IN_USE, id.value, 0);
      return fixed.item;
    });
  }

  @Override
  public File folder(Kind kind) {
    return folders.folder(kind);
  }

  @Override
  public long totalBytes() {
    long bytes = 0;
    for (LibraryItem item : items) bytes += item.bytes;
    return bytes;
  }

  @Override
  public File newFile(Kind kind) throws IOException {
    File folder = folders.folder(kind);
    Files.createDirectories(folder.toPath());
    synchronized (this) {
      String name = folders.unused();
      for (int i = 2; writing.contains(name); i++) name = name.substring(0, 19) + "_" + i + LibraryFolders.END;
      writing.add(name);
      return new File(folder, name);
    }
  }

  @Override
  public LibraryItem added(File file) throws IOException {
    synchronized (this) {
      writing.remove(file.getName());
    }
    Kind kind = file.getParentFile().equals(folders.folder(Kind.RECORDING)) ? Kind.RECORDING : Kind.CLIP;
    Known added = look(kind, file.toPath());
    if (added == null) throw new IOException(file + " is still being written");
    publish();
    if (kind == Kind.CLIP && context.settings().clipFolderLimitBytes > 0) context.files().execute(() -> limit(added.item.id));
    return added.item;
  }

  /**
   * Delete the oldest clips until the limit is met.
   *
   * <p>Favorites, clips a project uses and the clip just saved are never deleted. Must be called on the files thread.
   */
  void limit(SourceId newest) {
    long limit = context.settings().clipFolderLimitBytes;
    if (limit <= 0) return;
    List<LibraryItem> clips = new ArrayList<>();
    long bytes = 0;
    for (LibraryItem item : items) {
      if (item.kind != Kind.CLIP) continue;
      clips.add(item);
      bytes += item.bytes;
    }
    if (bytes <= limit) return;
    Set<SourceId> used = projects.used();
    boolean changed = false;
    for (int i = clips.size() - 1; i >= (newest == null ? 1 : 0) && bytes > limit; i--) {
      LibraryItem clip = clips.get(i);
      if (clip.favourite || used.contains(clip.id) || clip.id.equals(newest)) continue;
      try {
        delete(clip.id, false);
        bytes -= clip.bytes;
        changed = true;
      } catch (IOException e) {
        EngineImpl.LOG.warn("The old clip {} was not deleted: {}", clip.id, e.toString());
      }
    }
    if (changed) publish();
  }
}
