package dev.replay.api;

import java.util.Arrays;

/**
 * The base of the immutable data classes. Two are equal if all of their fields are.
 */
abstract class Value {
  /**
   * Returns all fields in the order of the constructor.
   */
  abstract Object[] values();

  @Override
  public final boolean equals(Object other) {
    return this == other || other != null && other.getClass() == getClass()
        && Arrays.deepEquals(values(), ((Value) other).values());
  }

  @Override
  public final int hashCode() {
    return Arrays.deepHashCode(values());
  }

  @Override
  public String toString() {
    return getClass().getSimpleName() + Arrays.deepToString(values());
  }
}
