package dev.replay.record;

import dev.replay.engine.EngineImpl;
import dev.replay.sound.ImaAdpcm;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * The "Replay microphone" thread, which reads the default input device in frames of 20 ms along with when each began.
 *
 * <p>The device is only open while an instance exists.
 */
final class Microphone {
  /**
   * Where the sound comes from. Tests replace this.
   */
  interface Source {
    TargetDataLine line(AudioFormat format) throws LineUnavailableException;
  }

  static final class Frame {
    /**
     * When the frame began, in {@code System.nanoTime}.
     */
    final long start;

    /**
     * The sound as {@link ImaAdpcm}.
     */
    final byte[] data;

    Frame(long start, byte[] data) {
      this.start = start;
      this.data = data;
    }
  }

  private static final AudioFormat FORMAT = new AudioFormat(48000, 16, 1, true, false);
  private static final int BYTES = ImaAdpcm.SAMPLES * 2;
  private static final long LENGTH = 20_000_000, SECOND = 1_000_000_000;

  /**
   * How long there may be no frame before the device counts as lost, and how long only exact zeros before another one
   * is tried.
   */
  private static final long LOST = SECOND, DEAD = 10 * SECOND;
  private static final int RETRY = 2000, MOST = 500;

  static Source source = AudioSystem::getTargetDataLine;

  private final ConcurrentLinkedQueue<Frame> frames = new ConcurrentLinkedQueue<>();
  private final ImaAdpcm codec = new ImaAdpcm();

  /**
   * The time up to which all sound is in frames.
   */
  private volatile long heard;
  private volatile boolean closed, open, failed;

  Microphone() {
    Thread thread = new Thread(this::run, "Replay microphone");
    thread.setDaemon(true);
    thread.start();
  }

  /**
   * Whether the device cannot be used.
   *
   * <p>It is retried all the time.
   */
  boolean failed() {
    return failed;
  }

  /**
   * Close the device, which takes a frame or two.
   */
  void close() {
    closed = true;
    synchronized (this) {
      notifyAll();
    }
  }

  /**
   * Returns the oldest frame that began before a time, or null.
   */
  Frame next(long then) {
    Frame first = frames.peek();
    return first == null || first.start >= then ? null : frames.poll();
  }

  /**
   * Wait until everything that began before a time is there, but not much longer than a device needs.
   */
  void await(long then) {
    while (open && !closed && heard < then && System.nanoTime() - then < 3 * SECOND / 10) pause(5);
  }

  private synchronized void pause(int millis) {
    if (closed) return;
    try {
      wait(millis);
    } catch (InterruptedException e) {
      closed = true;
    }
  }

  private void run() {
    while (!closed) {
      String why;
      try (TargetDataLine line = source.line(FORMAT)) {
        line.open(FORMAT, BYTES * 10);
        line.start();
        why = listen(line) ? null : "it went away";
      } catch (LineUnavailableException | RuntimeException e) {
        why = e.toString();
      }
      open = false;
      if (closed) break;
      if (why == null) continue;
      if (!failed) EngineImpl.LOG.warn("The microphone does not work: {}", why);
      failed = true;
      pause(RETRY);
    }
    open = false;
  }

  /**
   * Read until the device is lost or nobody needs it.
   *
   * @return Whether to only check again which device is there.
   */
  private boolean listen(TargetDataLine line) {
    byte[] bytes = new byte[BYTES];
    short[] pcm = new short[ImaAdpcm.SAMPLES];
    FrameClock clock = new FrameClock(LENGTH);
    long last = System.nanoTime(), loud = last;
    while (!closed) {
      int there = line.available();
      long now = System.nanoTime();
      if (there < BYTES) {
        if (now - last > LOST) return false;
        pause(5);
        continue;
      }
      if (line.read(bytes, 0, BYTES) < BYTES) return false;
      last = now;
      long start = clock.frame(now - LENGTH * there / BYTES);
      boolean silent = true;
      for (int i = 0; i < pcm.length; i++) {
        pcm[i] = (short) (bytes[i * 2] & 255 | bytes[i * 2 + 1] << 8);
        if (pcm[i] != 0) silent = false;
      }
      if (!silent) {
        loud = now;
        frames.add(new Frame(start, codec.encode(pcm, 0)));
        if (frames.size() > MOST) frames.poll();
      } else if (now - loud > DEAD) {
        return true;
      }
      heard = start + LENGTH;
      open = true;
      failed = false;
    }
    return true;
  }
}
