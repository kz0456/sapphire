package dev.replay.api;

/**
 * What went wrong as a code. The UI chooses the words.
 */
public final class ReplayError extends Value {
  /**
   * {@code FORBIDDEN} means the server does not allow recording mods.
   */
  public enum Code {
    INTERNAL, IO, DISK_FULL, DISK_LOW, FILE_MISSING, FILE_DAMAGED, FILE_EMPTY, WRONG_VERSION, NEWER_FORMAT,
    IN_WORLD, NOT_IN_WORLD, NOTHING_BUFFERED, BUSY, ALREADY_RECORDING, NAME_TAKEN, NAME_INVALID, IN_USE, FORBIDDEN,
    MICROPHONE_FAILED, FFMPEG_MISSING, FFMPEG_FAILED, NO_ENCODER, FORMAT_UNSUPPORTED, SIZE_UNSUPPORTED,

    /**
     * {@code targetBytes} is too small. The number is the least it takes.
     */
    LIMIT_TOO_SMALL,
    DOWNLOAD_FAILED, HASH_MISMATCH, PROJECT_EMPTY, PROJECT_DAMAGED, LOAD_TIMEOUT,

    /**
     * The game could not load a resource pack.
     */
    PACK_BROKEN,
    NO_BIN            // the recycle bin cannot take the file, it is still there
  }

  public final Code code;

  /**
   * Additional details for the log and the UI. Can be empty.
   */
  public final String detail;

  /**
   * A number such as the bytes needed or the protocol, or 0 if there is none.
   */
  public final long number;

  public ReplayError(Code code, String detail, long number) {
    this.code = code;
    this.detail = detail == null ? "" : detail;
    this.number = number;
  }

  public static ReplayError of(Code code) {
    return new ReplayError(code, "", 0);
  }

  public static ReplayError of(Code code, Throwable cause) {
    return new ReplayError(code, String.valueOf(cause), 0);
  }

  @Override
  Object[] values() {
    return new Object[] {code, detail, number};
  }
}
