package dev.replay.api;

/**
 * Identifies a recording or clip by its file name without the folder.
 *
 * <p>Stays the same when the shown name changes.
 */
public final class SourceId {
  public final String value;

  public SourceId(String value) {
    this.value = value == null ? "" : value;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof SourceId && ((SourceId) other).value.equals(value);
  }

  @Override
  public int hashCode() {
    return value.hashCode();
  }

  @Override
  public String toString() {
    return value;
  }
}
