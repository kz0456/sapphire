package dev.replay.record;

import dev.replay.api.ReplayError;
import java.io.File;
import java.util.function.ToLongFunction;

/**
 * The limits of free disk space.
 */
final class Disk {
  /**
   * The space below which a recording does not start, a warning is shown, and a running recording ends.
   */
  static final long START = 1L << 30, WARN = 2L << 30, STOP = 300L << 20;

  /**
   * The space below which a failed write counts as a full disk, no matter what language its message is in.
   */
  private static final long FULL = 64L << 20;

  /**
   * Returns the free space of a drive. Tests replace this with a full disk.
   */
  static ToLongFunction<File> free = File::getUsableSpace;

  private Disk() {}

  static ReplayError error(Throwable why, long free) {
    boolean full = free < FULL || String.valueOf(why.getMessage()).contains("space");
    return ReplayError.of(full ? ReplayError.Code.DISK_FULL : ReplayError.Code.IO, why);
  }
}
