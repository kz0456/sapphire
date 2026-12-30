package dev.replay.library;

import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.LibraryItem;
import dev.replay.api.LibraryItem.Health;
import dev.replay.api.ReplayError;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.format.FileInfo;
import dev.replay.format.FormatException;
import dev.replay.format.ReplayReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/**
 * Reads what the library shows about a file.
 */
final class ItemReader {
  private final int protocol;

  ItemReader(int protocol) {
    this.protocol = protocol;
  }

  /**
   * Read an item without its name and favorite. Null if a game is still writing it.
   */
  LibraryItem read(LibraryItem.Kind kind, Path file) throws IOException {
    SourceId id = new SourceId(file.getFileName().toString());
    long changed = Files.getLastModifiedTime(file).toMillis(), bytes = Files.size(file);
    try (ReplayReader reader = new ReplayReader(file.toFile())) {
      if (!reader.whole() && reader.inUse()) return null;
      FileInfo info = reader.info();
      Health health = info.protocol != protocol ? Health.WRONG_VERSION : info.endTick <= info.startTick ? Health.UNREADABLE
          : reader.whole() ? Health.GOOD : Health.DAMAGED;
      return item(id, kind, health, info.createdMillis > 0 ? info.createdMillis : changed, bytes, info);
    } catch (FormatException e) {
      if (ReplayReader.inUse(file)) return null;
      Health health = e.code == ReplayError.Code.NEWER_FORMAT ? Health.NEWER_FORMAT : Health.UNREADABLE;
      return item(id, kind, health, changed, bytes, new FileInfo());
    }
  }

  private static LibraryItem item(SourceId id, LibraryItem.Kind kind, Health health, long created, long bytes, FileInfo info) {
    Map<HighlightKind, Integer> marks = new EnumMap<>(HighlightKind.class);
    for (Highlight mark : info.marks) marks.merge(mark.kind, 1, Integer::sum);
    return new LibraryItem(id, kind, health, "", created, bytes, info.startTick, info.endTick, info.gameVersion, info.server,
        info.player.name == null ? "" : info.player.name, false, marks, cover(info));
  }

  /**
   * Returns the tick of the cover, which is the last of the best moments, or two thirds in if there is none.
   */
  private static int cover(FileInfo info) {
    HighlightKind[] best = {HighlightKind.FINAL_KILL, HighlightKind.BED, HighlightKind.KILL, HighlightKind.COMBO, HighlightKind.MARKER};
    for (HighlightKind kind : best)
      for (int i = info.marks.size() - 1; i >= 0; i--)
        if (info.marks.get(i).kind == kind) return Math.max(info.startTick, Math.min(info.endTick - 1, info.marks.get(i).tick));
    return info.startTick + (int) ((info.endTick - (long) info.startTick) * 2 / 3);
  }

  /**
   * Read the whole file once, so any damage is known.
   */
  static SourceDetails details(LibraryItem item, Path file) throws IOException {
    try (ReplayReader reader = new ReplayReader(file.toFile())) {
      reader.check();
      FileInfo info = reader.info();
      return new SourceDetails(item, info.marks, info.takes, info.screens, info.damaged, info.activity, info.width, info.height);
    }
  }
}
