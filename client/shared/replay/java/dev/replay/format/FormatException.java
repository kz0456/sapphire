package dev.replay.format;

import dev.replay.api.ReplayError;
import java.io.IOException;

/**
 * Thrown for a file which cannot be used, with the reason as a code for the player.
 */
public final class FormatException extends IOException {
  public final ReplayError.Code code;
  public final long number;

  public FormatException(ReplayError.Code code, String message, long number) {
    super(message);
    this.code = code;
    this.number = number;
  }

  /**
   * Returns the error to show for any problem with a file.
   */
  public static ReplayError error(Throwable why) {
    if (why instanceof FormatException) {
      FormatException e = (FormatException) why;
      return new ReplayError(e.code, e.getMessage(), e.number);
    }
    if (why instanceof java.nio.file.NoSuchFileException || why instanceof java.io.FileNotFoundException)
      return ReplayError.of(ReplayError.Code.FILE_MISSING, why);
    if (why instanceof IOException)
      return ReplayError.of(diskFull((IOException) why) ? ReplayError.Code.DISK_FULL : ReplayError.Code.IO, why);
    return ReplayError.of(ReplayError.Code.INTERNAL, why);
  }

  /**
   * Whether the disk is full.
   *
   * <p>Java has no exception for this. The Windows errors 112 and 39 come as text in the system's language.
   */
  public static boolean diskFull(IOException e) {
    String text = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
    return text.contains("not enough space") || text.contains("no space left") || text.contains("disk is full");
  }
}
