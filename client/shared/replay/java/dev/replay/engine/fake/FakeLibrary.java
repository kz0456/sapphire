package dev.replay.engine.fake;

import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Job;
import dev.replay.api.Library;
import dev.replay.api.LibraryItem;
import dev.replay.api.LibraryItem.Health;
import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.api.Span;
import dev.replay.engine.EngineContext;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class FakeLibrary implements Library {
  private static final long HOUR = 3_600_000;
  private static final String[] SERVERS = {"minemen.club", "mc.hypixel.net", "strafepvp.net", "",
      "eu.practice.a-server-with-a-very-long-name.example.org:25570"};

  private final EngineContext context;
  private final FakeProjects projects;
  private final List<LibraryItem> items = new ArrayList<>();
  private final long now = System.currentTimeMillis();
  private boolean scanned = !Fake.is("library", "slow");

  public FakeLibrary(EngineContext context, FakeProjects projects) {
    this.context = context;
    this.projects = projects;
    if (Fake.is("library", "empty")) return;
    clip(0.05, 0, 600, "", 5, 1, 0, 0);
    clip(0.4, 0, 600, "Clutch", 7, 1, 1, 0);
    recording(1.1, 0, 21_400, "", Health.GOOD, 6);
    clip(1.3, 1, 1200, "", 0, 0, 1, 1);
    clip(2, 1, 600, "Bridge fight with the whole red team at their bed, then the void", 12, 2, 0, 0);
    recording(4, 1, 48_000, "Bedwars, four games", Health.GOOD, 14);
    clip(6, 2, 100, "", 0, 0, 0, 0);
    clip(20, 0, 300, "", 6, 0, 0, 0);
    clip(26, 0, 600, "3v3 \u00e9chec \u2014 \u65e5\u672c\u8a9e", 5, 1, 0, 0);
    recording(27, 0, 9_600, "", Health.DAMAGED, 3);
    clip(28, 3, 600, "", 0, 0, 0, 0);
    clip(29, 4, 2400, "", 9, 3, 1, 1);
    recording(49, 4, 72_000 * 3, "Whole evening", Health.GOOD, 40);
    clip(50, 0, 600, "", 5, 0, 0, 0);
    clip(51, 0, 600, "", 5, 1, 0, 0);
    bad(75, 0, Kind.CLIP, Health.WRONG_VERSION, "Other version");
    bad(76, 1, Kind.RECORDING, Health.WRONG_VERSION, "");
    clip(100, 2, 600, "", 8, 2, 0, 0);
    clip(101, 1, 400, "", 0, 0, 0, 1);
    recording(24 * 6, 3, 1_300, "Testing a map alone", Health.GOOD, 0);
    bad(24 * 9, 2, Kind.CLIP, Health.NEWER_FORMAT, "");
    bad(24 * 12, 0, Kind.RECORDING, Health.UNREADABLE, "");
    clip(24 * 20, 1, 600, "", 5, 1, 0, 0);
    clip(24 * 45, 0, 600, "Old but good", 11, 2, 0, 0);
    recording(24 * 200, 1, 30_000, "", Health.GOOD, 9);
    if (Fake.is("library", "many"))
      for (int i = 0; items.size() < 500; i++) clip(24 * 201 + i * 5, i % SERVERS.length, 200 + i % 9 * 200, "", i % 12, i % 3, 0, 0);
  }

  private void clip(double hoursAgo, int server, int ticks, String name, int combo, int kills, int finals, int beds) {
    Map<HighlightKind, Integer> marks = new EnumMap<>(HighlightKind.class);
    if (combo > 0) marks.put(HighlightKind.COMBO, 1 + combo / 6);
    if (kills > 0) marks.put(HighlightKind.KILL, kills);
    if (finals > 0) marks.put(HighlightKind.FINAL_KILL, finals);
    if (beds > 0) marks.put(HighlightKind.BED, beds);
    add(Kind.CLIP, Health.GOOD, hoursAgo, server, 12_000, 12_000 + ticks, name, marks, Fake.gameVersion(), ticks * 2600L);
  }

  private void recording(double hoursAgo, int server, int ticks, String name, Health health, int marks) {
    Map<HighlightKind, Integer> kinds = new EnumMap<>(HighlightKind.class);
    for (int i = 0; i < marks; i++) kinds.merge(HighlightKind.values()[i * 7 % 5], 1, Integer::sum);
    add(Kind.RECORDING, health, hoursAgo, server, 40, 40 + ticks, name, kinds, Fake.gameVersion(), ticks * 1100L);
  }

  private void bad(double hoursAgo, int server, Kind kind, Health health, String name) {
    String version = Fake.gameVersion().equals("1.8.9") ? "1.7.10" : "1.8.9";
    boolean unreadable = health == Health.UNREADABLE;
    add(kind, health, hoursAgo, server, 0, unreadable ? 0 : 900, name, null,
        health == Health.WRONG_VERSION ? version : unreadable ? "" : Fake.gameVersion(), unreadable ? 812 : 2_400_000);
  }

  private LibraryItem add(Kind kind, Health health, double hoursAgo, int server, int start, int end, String name,
      Map<HighlightKind, Integer> marks, String version, long bytes) {
    SourceId id = new SourceId((kind == Kind.CLIP ? "clip-" : "recording-") + String.format("%04d", items.size() + 1) + ".srpl");
    LibraryItem item = new LibraryItem(id, kind, health, name, now - (long) (hoursAgo * HOUR), bytes, start, end, version,
        SERVERS[server], "Player", items.size() % 6 == 1, marks, start + (end - start) * 2 / 3);
    items.add(item);
    return item;
  }

  /**
   * Create an item recorded by the fake recorder.
   */
  LibraryItem saved(Kind kind, int ticks, Map<HighlightKind, Integer> marks) {
    LibraryItem item = add(kind, Health.GOOD, (now - System.currentTimeMillis()) / (double) HOUR, 0, 0, Math.max(1, ticks), "", marks,
        Fake.gameVersion(), ticks * 2000L + 900_000);
    sort();
    context.events().libraryChanged();
    return item;
  }

  private void sort() {
    items.sort((a, b) -> Long.compare(b.createdMillis, a.createdMillis));
  }

  @Override
  public List<LibraryItem> items() {
    return scanned ? Collections.unmodifiableList(new ArrayList<>(items)) : Collections.emptyList();
  }

  @Override
  public Job<Void> refresh() {
    return Fake.timed(context, scanned ? 0.4 : 3, () -> {
      scanned = true;
      context.events().libraryChanged();
      return null;
    });
  }

  @Override
  public LibraryItem find(SourceId id) {
    for (LibraryItem item : items) if (item.id.equals(id)) return item;
    return null;
  }

  @Override
  public File file(SourceId id) {
    LibraryItem item = find(id);
    return item == null ? null : new File(folder(item.kind), id.value);
  }

  @Override
  public Job<SourceDetails> details(SourceId id) {
    LibraryItem item = find(id);
    if (item == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    if (!item.playable()) return context.failed(ReplayError.of(reason(item.health)));
    return Fake.timed(context, 0.15, () -> details(item));
  }

  static ReplayError.Code reason(Health health) {
    switch (health) {
      case WRONG_VERSION: return ReplayError.Code.WRONG_VERSION;
      case NEWER_FORMAT: return ReplayError.Code.NEWER_FORMAT;
      default: return ReplayError.Code.FILE_DAMAGED;
    }
  }

  static SourceDetails details(LibraryItem item) {
    Random random = new Random(item.id.hashCode());
    int length = item.endTick - item.startTick;
    List<Highlight> marks = new ArrayList<>();
    item.highlights.forEach((kind, count) -> {
      for (int i = 0; i < count; i++)
        marks.add(highlight(kind, item.startTick + length / 3 + random.nextInt(Math.max(1, length * 3 / 5)), 3 + random.nextInt(9)));
    });
    marks.sort((a, b) -> a.tick - b.tick);
    List<Span> screens = new ArrayList<>();
    for (int at = 200 + random.nextInt(400); at + 100 < length; at += 700 + random.nextInt(1500))
      screens.add(new Span(item.startTick + at, item.startTick + at + 20 + random.nextInt(80)));
    float[] activity = new float[(length + 9) / 10];
    for (int i = 0; i < activity.length; i++)
      activity[i] = (float) Math.max(0, Math.min(1, 0.35 + 0.3 * Math.sin(i / 7.0) + 0.35 * Math.sin(i / 2.3) * random.nextDouble()));
    List<Span> damaged = item.health == Health.DAMAGED
        ? Collections.singletonList(new Span(item.startTick + length / 2, item.startTick + length / 2 + 400)) : null;
    return new SourceDetails(item, marks, Collections.singletonList(new Span(item.startTick, item.endTick)), screens, damaged,
        activity, 1920, 1080);
  }

  static Highlight highlight(HighlightKind kind, int tick, int combo) {
    int[] colours = {0xFFFFAA00, 0xFFFF5555, 0xFFFF55FF, 0xFF55FFFF, 0xFFFFFFFF};
    return new Highlight(kind, tick, colours[kind.ordinal()], kind == HighlightKind.MARKER ? "Look here" : "",
        kind == HighlightKind.COMBO ? combo : 1);
  }

  private void replace(LibraryItem item) {
    items.replaceAll(old -> old.id.equals(item.id) ? item : old);
    context.events().libraryChanged();
  }

  @Override
  public ReplayError rename(SourceId id, String name) {
    LibraryItem item = find(id);
    if (item == null) return ReplayError.of(ReplayError.Code.FILE_MISSING);
    replace(item.withName(name.trim()));
    return null;
  }

  @Override
  public void favourite(SourceId id, boolean on) {
    LibraryItem item = find(id);
    if (item != null) replace(item.withFavourite(on));
  }

  @Override
  public List<String> usedBy(SourceId id) {
    return projects.using(id);
  }

  @Override
  public Job<Void> delete(Collection<SourceId> ids, boolean forGood) {
    if (!forGood && Fake.is("bin", "none")) return context.failed(ReplayError.of(ReplayError.Code.NO_BIN));
    List<SourceId> gone = new ArrayList<>(ids);
    return Fake.timed(context, 0.3, () -> {
      items.removeIf(item -> gone.contains(item.id));
      context.events().libraryChanged();
      return null;
    });
  }

  @Override
  public Job<LibraryItem> repair(SourceId id) {
    LibraryItem i = find(id);
    if (i == null) return context.failed(ReplayError.of(ReplayError.Code.FILE_MISSING));
    if (i.health != Health.DAMAGED) return context.failed(ReplayError.of(ReplayError.Code.FILE_DAMAGED));
    return Fake.timed(context, 2, () -> {
      LibraryItem fixed = new LibraryItem(i.id, i.kind, Health.GOOD, i.name, i.createdMillis, i.bytes, i.startTick, i.endTick,
          i.gameVersion, i.server, i.player, i.favourite, i.highlights, i.thumbnailTick);
      replace(fixed);
      return fixed;
    });
  }

  @Override
  public File folder(Kind kind) {
    return new File(context.folder(), kind == Kind.CLIP ? "clips" : "recordings");
  }

  @Override
  public long totalBytes() {
    long bytes = 0;
    for (LibraryItem item : items) bytes += item.bytes;
    return bytes;
  }
}
