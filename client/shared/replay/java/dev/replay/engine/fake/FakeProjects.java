package dev.replay.engine.fake;

import dev.replay.api.CameraKey;
import dev.replay.api.CameraPose;
import dev.replay.api.Clip;
import dev.replay.api.Job;
import dev.replay.api.LibraryItem;
import dev.replay.api.LoadedProject;
import dev.replay.api.Project;
import dev.replay.api.ProjectInfo;
import dev.replay.api.Projects;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceId;
import dev.replay.api.Speed;
import dev.replay.api.Title;
import dev.replay.engine.EngineContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class FakeProjects implements Projects {
  private static final String BROKEN = "Broken";
  private static final SourceId GONE = new SourceId("clip-9999.srpl");

  private final EngineContext context;
  private final Map<String, Project> projects = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  private final Map<String, Long> changed = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  private String last;

  public FakeProjects(EngineContext context) {
    this.context = context;
  }

  public void fill(List<LibraryItem> items) {
    List<LibraryItem> usable = new ArrayList<>();
    for (LibraryItem item : items) if (item.playable()) usable.add(item);
    if (usable.size() < 6) return;
    Clip first = clip(1, usable.get(0)).withCrossfade(20).withFadeIn(20).withKeys(Arrays.asList(
        key(usable.get(0).startTick + 100, 0, 6), key(usable.get(0).startTick + 260, 90, 9), key(usable.get(0).startTick + 420, 200, 5)));
    Clip second = clip(2, usable.get(1)).withSpeed(Speed.HALF).withEnd(usable.get(1).startTick + 200);
    Clip third = clip(3, usable.get(3)).withFadeOut(40);
    put(new Project("Best of December", Arrays.asList(first, second, third), Arrays.asList(
        new Title(4, 20, 100, "Best of December", 0.5F, 0.4F, 0.1F, 0xFFFFFFFF, Title.Back.NONE, 10),
        new Title(5, 640, 760, "7 hit combo\nand the final kill", 0.5F, 0.85F, 0.05F, 0xFFFFAA00, Title.Back.ROUNDED, 6)), null, 6, null), 2);
    put(new Project("Missing file", Arrays.asList(clip(1, usable.get(4)), clip(2, usable.get(5)).withSource(GONE)), null, null, 3, null), 30);
    put(Project.empty("Untitled"), 60);
    if (Fake.is("project", "damaged")) put(Project.empty(BROKEN), 1);
    last = "Best of December";
  }

  private static Clip clip(int id, LibraryItem item) {
    return new Clip(id, item.id, item.startTick, item.endTick, item.startTick, item.endTick, Speed.NORMAL, 0, 0, 0, 1, null, null,
        null, false, null, null);
  }

  private static CameraKey key(int tick, double angle, double distance) {
    double a = Math.toRadians(angle);
    return new CameraKey(tick, new CameraPose(Math.cos(a) * distance, 68, Math.sin(a) * distance, (float) angle + 90, 20, 0, 70), false,
        CameraKey.Easing.LINEAR);
  }

  private void put(Project project, double hoursAgo) {
    projects.put(project.name, project);
    changed.put(project.name, System.currentTimeMillis() - (long) (hoursAgo * 3_600_000));
  }

  List<String> using(SourceId id) {
    List<String> names = new ArrayList<>();
    for (Project p : projects.values()) if (p.clips.stream().anyMatch(c -> id.equals(c.source))) names.add(p.name);
    return names;
  }

  @Override
  public List<ProjectInfo> list() {
    List<ProjectInfo> list = new ArrayList<>();
    for (Project p : projects.values()) {
      Clip cover = p.clips.isEmpty() ? null : p.clips.get(0);
      list.add(new ProjectInfo(p.name, changed.get(p.name), p.duration(), p.clips.size(), cover == null ? null : cover.source,
          cover == null ? 0 : cover.start));
    }
    list.sort((a, b) -> Long.compare(b.changedMillis, a.changedMillis));
    return list;
  }

  @Override
  public Job<LoadedProject> load(String name) {
    Project project = projects.get(name);
    if (project == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    if (project.name.equals(BROKEN)) return context.failed(ReplayError.of(ReplayError.Code.PROJECT_DAMAGED));
    List<Integer> missing = new ArrayList<>();
    for (Clip clip : project.clips) if (GONE.equals(clip.source)) missing.add(clip.id);
    return Fake.timed(context, 0.1, () -> new LoadedProject(project, missing, false));
  }

  @Override
  public void save(Project project) {
    put(project, 0);
  }

  @Override
  public ReplayError saveError() {
    return null;
  }

  private String free(String wished) {
    String base = wished == null || wished.trim().isEmpty() ? "Untitled" : wished.trim();
    String name = base;
    for (int i = 2; projects.containsKey(name); i++) name = base + " " + i;
    return name;
  }

  @Override
  public Job<Project> create(String wishedName) {
    return copyOf(Project.empty(free(wishedName)));
  }

  private Job<Project> copyOf(Project project) {
    put(project, 0);
    return Fake.timed(context, 0.05, () -> project);
  }

  @Override
  public ReplayError rename(String from, String to) {
    Project project = projects.get(from);
    String name = to == null ? "" : to.trim();
    if (project == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
    if (name.isEmpty()) return ReplayError.of(ReplayError.Code.NAME_INVALID);
    if (projects.containsKey(name) && !name.equalsIgnoreCase(from)) return ReplayError.of(ReplayError.Code.NAME_TAKEN);
    projects.remove(from);
    changed.remove(from);
    put(project.withName(name), 0);
    if (from.equals(last)) last = name;
    return null;
  }

  @Override
  public ReplayError delete(String name) {
    if (projects.remove(name) == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
    changed.remove(name);
    if (name.equals(last)) last = null;
    return null;
  }

  @Override
  public void discard(String name) {
    delete(name);
  }

  @Override
  public Job<Project> copy(String from, String wishedName) {
    Project project = projects.get(from);
    if (project == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    return copyOf(project.withName(free(wishedName)));
  }

  @Override
  public String last() {
    return last;
  }

  @Override
  public void last(String name) {
    last = name;
  }
}
