package dev.replay.api;

import java.io.File;
import java.util.Collection;
import java.util.List;

public interface Library {
  /**
   * Returns the items found by the last scan with the newest first. Empty before the first scan.
   */
  List<LibraryItem> items();
  Job<Void> refresh();

  /**
   * Returns the item with this id, or null if it is unknown.
   */
  LibraryItem find(SourceId id);

  /**
   * Returns the file of an item, or null if it is unknown. Used to show it in its folder and to copy it.
   */
  File file(SourceId id);
  Job<SourceDetails> details(SourceId id);

  /**
   * Change the shown name only, which has at most 64 characters.
   */
  ReplayError rename(SourceId id, String name);
  void favourite(SourceId id, boolean on);

  /**
   * Returns the names of the projects which use this file.
   */
  List<String> usedBy(SourceId id);

  /**
   * Move files to the recycle bin.
   *
   * <p>The job fails with {@code NO_BIN} if some cannot be moved there, and these are kept.
   *
   * @param forGood Whether to delete the files without using the recycle bin.
   */
  Job<Void> delete(Collection<SourceId> ids, boolean forGood);

  /**
   * Write a new index for a damaged file. The original is kept with a .bak extension.
   */
  Job<LibraryItem> repair(SourceId id);
  File folder(LibraryItem.Kind kind);
  long totalBytes();
}
