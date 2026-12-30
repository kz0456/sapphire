package dev.replay.engine;

import dev.replay.api.EngineListener;
import dev.replay.api.EngineSettings;
import dev.replay.api.ReplayError;
import java.io.File;
import java.util.concurrent.Executor;

/**
 * What the engine provides to its parts.
 *
 * <p>Can be used from any thread unless stated otherwise.
 */
public interface EngineContext {
  /**
   * Returns the game's folder for replays, which may not exist yet.
   */
  File folder();
  EngineSettings settings();

  /**
   * Make a service available under its interface.
   *
   * <p>This is one from {@code dev.replay.api} or one shared between packages.
   */
  <T> void provide(Class<T> type, T service);

  /**
   * Returns a service, or null if its package is missing.
   */
  <T> T find(Class<T> type);

  /**
   * Run a task on the client thread in the next game loop.
   */
  void post(Runnable task);

  /**
   * Returns a listener whose calls reach every listener on the client thread in the next game loop.
   */
  EngineListener events();
  <T> WorkJob<T> job();
  <T> WorkJob<T> failed(ReplayError error);

  /**
   * Whether the current server forbids recording mods.
   *
   * <p>The recorder checks this every tick, as it is only a read. If it does, a running recording is finished, the buffer
   * is dropped, and starting a recording or saving a clip fails with {@code FORBIDDEN}. The rule arrives a few ticks
   * after joining. Must be called on the client thread.
   */
  boolean recordingForbidden();

  /**
   * Returns the "Replay files" thread for the library, projects and settings. It ends by itself when idle.
   */
  Executor files();
}
