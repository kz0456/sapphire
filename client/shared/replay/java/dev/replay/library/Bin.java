package dev.replay.library;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Removes files the player no longer wants.
 *
 * <p>A missing file is fine. Fails with {@code NO_BIN} if it could only be deleted permanently.
 */
public interface Bin {
  void delete(Path file) throws IOException;
}
