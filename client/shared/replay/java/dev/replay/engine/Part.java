package dev.replay.engine;

import dev.replay.api.EngineSettings;

/**
 * One package's part of the engine.
 *
 * <p>{@code EngineImpl.PARTS} lists the classes, which need a public constructor without arguments. Classes which do not
 * exist are skipped.
 */
public interface Part {
  /**
   * Invoked once on the client thread while the game starts.
   *
   * <p>This should only provide services. Threads, files and OpenGL must not be used before something needs them. Other
   * parts may not have started yet, so {@link EngineContext#find} should be called later.
   */
  void start(EngineContext context) throws Exception;
  default void settingsChanged(EngineSettings before, EngineSettings now) {}

  /**
   * Invoked on the client thread when the game closes. Files should be finished here.
   */
  default void shutdown() {}
}
