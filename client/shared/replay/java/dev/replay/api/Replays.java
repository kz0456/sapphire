package dev.replay.api;

import dev.replay.engine.EngineImpl;

/**
 * The entry point. Rules for the whole package:
 * <ul>
 * <li>Everything is called on the client thread. Callbacks are invoked on the client thread, once per game loop and
 * never
 * from inside the call that caused them.
 * <li>Nothing blocks. Long work returns a {@link Job}.
 * <li>Nothing throws for problems with files or input. These fail the job or return a {@link ReplayError}.
 * <li>Data classes are immutable and clamp their values. {@code withX} returns a changed copy. Null is only used where
 * stated.
 * </ul>
 */
public final class Replays {
  private Replays() {}

  /**
   * Returns the engine. Never null.
   */
  public static ReplayEngine engine() {
    return EngineImpl.instance();
  }
}
