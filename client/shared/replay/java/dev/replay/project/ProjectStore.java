package dev.replay.project;

import dev.replay.api.Clip;
import dev.replay.api.Job;
import dev.replay.api.LoadedProject;
import dev.replay.api.Project;
import dev.replay.api.ProjectInfo;
import dev.replay.api.Projects;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceId;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import dev.replay.format.FormatException;
import dev.replay.library.Bin;
import dev.replay.library.LibraryState;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * The projects on disk.
 *
 * <p>Names and saves are kept in memory and answered from there. Everything that touches the disk runs on the files
 * thread, in the order it was asked for.
 */
public final class ProjectStore implements Projects {
  private static final String UNNAMED = "Untitled";

  private final EngineContext context;
  private final LibraryState state;
  private final Bin bin;
  private final Predicate<SourceId> exists;
  private final ProjectFiles files;
  private final Map<String, Entry> known = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

  /**
   * The newest versions that are not on disk yet.
   */
  private final Map<String, Project> unsaved = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  private boolean scanQueued, scanned, writing;
  private volatile ReplayError saveError;

  private static final class Entry {
    final ProjectInfo info;
    final Set<SourceId> sources;

    Entry(ProjectInfo info, Set<SourceId> sources) {
      this.info = info;
      this.sources = sources;
    }

    /**
     * Create an entry.
     *
     * @param p The project, or null if it is damaged.
     */
    Entry(String name, long changed, Project p) {
      sources = new HashSet<>();
      SourceId cover = null;
      int tick = 0;
      if (p != null) for (Clip clip : p.clips) {
        if (cover == null) tick = clip.start;
        if (cover == null) cover = clip.source;
        sources.add(clip.source);
      }
      info = new ProjectInfo(name, changed, p == null ? 0 : p.duration(), p == null ? 0 : p.clips.size(), cover, tick);
    }
  }

  /**
   * Create the store.
   *
   * @param exists Whether a file is in the library. Called on the files thread.
   */
  public ProjectStore(EngineContext context, LibraryState state, Bin bin, Predicate<SourceId> exists) {
    this.context = context;
    this.state = state;
    this.bin = bin;
    this.exists = exists;
    files = new ProjectFiles(context.folder().toPath().resolve("projects"));
  }

  /**
   * Read the folder again.
   */
  public synchronized void refresh() {
    if (scanQueued) return;
    scanQueued = true;
    context.files().execute(this::scan);
  }

  private void scan() {
    synchronized (this) {
      scanQueued = false;
    }
    Map<String, Entry> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    try {
      for (String name : files.names()) {
        Project project = null;
        try {
          project = files.read(name).project;
        } catch (IOException e) {
          EngineImpl.LOG.warn("Clips project {}: {}", name, e.toString());
        }
        found.put(name, new Entry(name, files.changed(name), project));
      }
    } catch (IOException e) {
      EngineImpl.LOG.error("The Clips projects could not be listed", e);
    }
    synchronized (this) {
      for (String name : unsaved.keySet()) if (known.containsKey(name)) found.put(name, known.get(name));
      known.clear();
      known.putAll(found);
      scanned = true;
    }
    context.events().libraryChanged();
  }

  /**
   * Make sure the names are known.
   *
   * <p>Must be called on the files thread.
   */
  private void needScan() {
    boolean needed;
    synchronized (this) {
      needed = !scanned;
    }
    if (needed) scan();
  }

  @Override
  public synchronized List<ProjectInfo> list() {
    if (!scanned) refresh();
    List<ProjectInfo> list = new ArrayList<>();
    for (Entry entry : known.values()) list.add(entry.info);
    list.sort((a, b) -> Long.compare(b.changedMillis, a.changedMillis));
    return list;
  }

  /**
   * Returns the names of the projects which use a file.
   */
  public synchronized List<String> using(SourceId id) {
    if (!scanned) refresh();
    List<String> names = new ArrayList<>();
    for (Entry entry : known.values()) if (entry.sources.contains(id)) names.add(entry.info.name);
    return names;
  }

  /**
   * Returns every file that is used by a project.
   *
   * <p>Must be called on the files thread.
   */
  public Set<SourceId> used() {
    needScan();
    Set<SourceId> used = new HashSet<>();
    synchronized (this) {
      for (Entry entry : known.values()) used.addAll(entry.sources);
    }
    return used;
  }

  private interface Work<T> {
    T run() throws IOException;
  }

  private <T> Job<T> job(Work<T> work) {
    WorkJob<T> job = context.job();
    context.files().execute(() -> {
      try {
        needScan();
        job.done(work.run());
      } catch (IOException | RuntimeException e) {
        job.fail(FormatException.error(e));
      }
    });
    return job;
  }

  /**
   * Read a project.
   *
   * <p>Must be called on the files thread.
   */
  private ProjectFiles.Read read(String name) throws IOException {
    synchronized (this) {
      Project newest = unsaved.get(name);
      if (newest != null) {
        ProjectFiles.Read read = new ProjectFiles.Read();
        read.project = newest;
        return read;
      }
      Entry entry = known.get(name);
      // the same way the file is written
      if (entry != null) name = entry.info.name;
    }
    return files.read(name);
  }

  @Override
  public Job<LoadedProject> load(String name) {
    return job(() -> {
      ProjectFiles.Read read = read(name == null ? "" : name);
      List<Integer> missing = new ArrayList<>();
      for (Clip clip : read.project.clips) if (!exists.test(clip.source)) missing.add(clip.id);
      return new LoadedProject(read.project, missing, read.fromBackup);
    });
  }

  @Override
  public synchronized void save(Project project) {
    if (project == null) return;
    String name = ProjectFiles.clean(project.name);
    Project next = name.equals(project.name) ? project : project.withName(name.isEmpty() ? UNNAMED : name);
    unsaved.put(next.name, next);
    known.put(next.name, new Entry(next.name, System.currentTimeMillis(), next));
    if (writing) return;
    writing = true;
    context.files().execute(this::write);
  }

  private void write() {
    ReplayError failure = null;
    List<Project> failed = new ArrayList<>();
    while (true) {
      Project next = null;
      synchronized (this) {
        for (Project p : unsaved.values()) if (next == null && failed.stream().noneMatch(f -> f == p)) next = p;
        if (next == null) {
          writing = false;
          saveError = failure;
          return;
        }
      }
      try {
        files.write(next);
        synchronized (this) {
          if (unsaved.get(next.name) == next) unsaved.remove(next.name);
        }
      } catch (IOException | RuntimeException e) {
        EngineImpl.LOG.error("Clips project {} was not saved", next.name, e);
        failure = FormatException.error(e);
        // it stays in memory for the next save
        failed.add(next);
      }
    }
  }

  @Override
  public ReplayError saveError() {
    return saveError;
  }

  /**
   * Add a project in a new file with a name nobody uses.
   *
   * <p>Must be called on the files thread once the names are known.
   */
  private Project add(Project project, String wishedName) throws IOException {
    String base = ProjectFiles.clean(wishedName);
    if (base.isEmpty()) base = UNNAMED;
    Project next;
    synchronized (this) {
      String name = base;
      for (int i = 2; known.containsKey(name) || Files.exists(files.file(name)); i++) {
        String end = " " + i;
        name = ProjectFiles.clean(base.substring(0, Math.min(base.length(), 64 - end.length()))) + end;
      }
      next = project.withName(name);
      known.put(name, new Entry(name, System.currentTimeMillis(), next));
    }
    try {
      files.write(next);
    } catch (IOException e) {
      synchronized (this) {
        known.remove(next.name);
      }
      throw e;
    }
    return next;
  }

  @Override
  public Job<Project> create(String wishedName) {
    return job(() -> add(Project.empty(""), wishedName));
  }

  @Override
  public Job<Project> copy(String from, String wishedName) {
    return job(() -> add(read(from == null ? "" : from).project, wishedName));
  }

  @Override
  public ReplayError rename(String from, String to) {
    String name = to == null ? "" : to.trim();
    if (name.isEmpty() || !name.equals(ProjectFiles.clean(name))) return ReplayError.of(ReplayError.Code.NAME_INVALID);
    synchronized (this) {
      Entry entry = from == null ? null : known.get(from);
      if (entry == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
      if (!name.equalsIgnoreCase(from) && known.containsKey(name)) return ReplayError.of(ReplayError.Code.NAME_TAKEN);
      String old = entry.info.name;
      if (old.equals(name)) return null;
      ProjectInfo i = entry.info;
      known.remove(old);
      known.put(name, new Entry(new ProjectInfo(name, i.changedMillis, i.duration, i.clips, i.cover, i.coverTick), entry.sources));
      Project waiting = unsaved.remove(old);
      disk("rename", () -> files.rename(old, name));
      if (waiting != null) save(waiting.withName(name));
      if (old.equalsIgnoreCase(last())) last(name);
    }
    return null;
  }

  @Override
  public ReplayError delete(String name) {
    return delete(name, true);
  }

  @Override
  public void discard(String name) {
    delete(name, false);
  }

  private ReplayError delete(String name, boolean toBin) {
    synchronized (this) {
      Entry entry = name == null ? null : known.remove(name);
      if (entry == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
      String old = entry.info.name;
      unsaved.remove(old);
      disk("delete", () -> {
        try {
          if (toBin) bin.delete(files.file(old));
        } catch (FormatException noBin) {
          // the player was already asked
        }
        Files.deleteIfExists(files.file(old));
        Files.deleteIfExists(files.backup(old));
      });
      if (old.equalsIgnoreCase(last())) last(null);
    }
    return null;
  }

  private interface DiskWork {
    void run() throws IOException;
  }

  /**
   * Run work on the disk.
   *
   * <p>The list shows what is really there if it fails.
   */
  private void disk(String what, DiskWork work) {
    context.files().execute(() -> {
      try {
        work.run();
      } catch (IOException e) {
        EngineImpl.LOG.error("Clips project: {} failed", what, e);
        saveError = FormatException.error(e);
        scan();
      }
    });
  }

  @Override
  public String last() {
    return state.lastProject();
  }

  @Override
  public void last(String name) {
    state.lastProject(name);
  }
}
