package dev.replay.library;

import dev.replay.api.LibraryItem;
import java.io.File;
import java.io.IOException;

/**
 * Adds new files to the library. Used by the recorder.
 *
 * <p>Must be used from worker threads.
 */
public interface LibraryIntake {
  /**
   * Returns a new file in the folder of that kind, with a name that is not used in either folder.
   */
  File newFile(LibraryItem.Kind kind) throws IOException;

  /**
   * Read a finished file and add it, respecting the size limit of the folder.
   */
  LibraryItem added(File file) throws IOException;
}
