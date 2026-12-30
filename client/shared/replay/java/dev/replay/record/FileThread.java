package dev.replay.record;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The "Replay writer" thread, which writes recordings and clips one after the other.
 *
 * <p>It ends by itself when idle.
 */
final class FileThread {
  private static final long MOST = 64L << 20;

  private final ThreadPoolExecutor thread = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), work -> {
    Thread t = new Thread(work, "Replay writer");
    t.setDaemon(true);
    t.setPriority(Thread.NORM_PRIORITY - 1);
    return t;
  });
  private final AtomicLong queued = new AtomicLong();

  FileThread() {
    thread.allowCoreThreadTimeOut(true);
  }

  void run(Runnable work) {
    thread.execute(work);
  }

  /**
   * Add work.
   *
   * @param bytes The memory held by the work.
   * @return False if the disk is too slow for what is already waiting.
   */
  boolean run(long bytes, Runnable work) {
    if (queued.get() + bytes > MOST) return false;
    queued.addAndGet(bytes);
    thread.execute(() -> {
      try {
        work.run();
      } finally {
        queued.addAndGet(-bytes);
      }
    });
    return true;
  }

  /**
   * Finish all work and stop.
   *
   * @return Whether everything was written.
   */
  boolean close(int seconds) {
    thread.shutdown();
    try {
      return thread.awaitTermination(seconds, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
