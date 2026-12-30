package dev.replay.engine;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import org.apache.logging.log4j.Logger;

/**
 * Runs tasks on the client thread. A task posted by another one runs one game loop later.
 */
final class Loop implements Executor {
  private final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
  private final Logger log;
  private volatile boolean waiting;

  Loop(Logger log) {
    this.log = log;
  }

  @Override
  public void execute(Runnable task) {
    tasks.add(task);
    waiting = true;
  }

  void run() {
    if (!waiting) return;
    waiting = false;
    for (int left = tasks.size(); left > 0; left--) {
      Runnable task = tasks.poll();
      if (task == null) return;
      try {
        task.run();
      } catch (Exception | LinkageError e) {
        log.error("A replay task failed", e);
      }
    }
  }
}
