package dev.replay.api;

import java.util.function.Consumer;

/**
 * Work that takes time.
 */
public interface Job<T> {
  enum State { RUNNING, DONE, FAILED, CANCELLED }

  State state();

  /**
   * Returns the progress from 0 to 1, or -1 if unknown. Never goes back.
   */
  double progress();

  /**
   * The estimated duration, or -1 if unknown.
   */
  long etaMillis();

  /**
   * Returns the result, or null unless the job is {@code DONE}.
   */
  T result();

  /**
   * Returns the error, or null unless the job is {@code FAILED}.
   */
  ReplayError error();

  /**
   * Cancel the job. This is safe at any time.
   */
  void cancel();

  Job<T> onEnd(Consumer<Job<T>> callback);
}
