package dev.hcfopt;

import java.util.concurrent.locks.LockSupport;

/**
 * Waits out the frame rate cap, but applies packets that arrive during the wait right away, so that the answers they
 * need are sent at once.
 *
 * <p>The frame timing matches Display.sync, where the next frame starts 1/fps after this one was due.
 */
public final class FrameWait {
    /**
     * The main thread while it waits.
     *
     * <p>The network thread wakes it when it hands over a packet.
     */
    private static volatile Thread waiter;
    private static volatile boolean queued;
    private static long nextFrame;

    /**
     * How long parking for 1 ms really takes, averaged like in LWJGL's Sync.
     *
     * <p>The last part of the wait is spun with yields.
     */
    private static long parkTime = 1_100_000L;

    private FrameWait() {}

    /**
     * Invoked when a task was handed to the main thread.
     */
    public static void queued() {
        queued = true;
        Thread t = waiter;
        if (t != null) LockSupport.unpark(t);
    }

    /**
     * Waits out the frame.
     *
     * @param apply Invoked whenever a task is handed over.
     */
    public static void sync(int fps, Runnable apply) {
        long frame = 1_000_000_000L / fps;
        long start = System.nanoTime();
        // after a lower cap or a stall, do not wait longer than one frame
        if (nextFrame - start > frame) nextFrame = start + frame;
        waiter = Thread.currentThread();
        try {
            for (;;) {
                if (queued) {
                    queued = false;
                    apply.run();
                }
                long now = System.nanoTime();
                long left = nextFrame - now;
                if (left <= 0) break;
                if (left > parkTime) {
                    LockSupport.parkNanos(1_000_000L);
                    // a packet cuts a park short, so only full parks count
                    if (!queued) parkTime = Math.min(20_000_000L, Math.max(500_000L, (parkTime * 7 + System.nanoTime() - now) / 8));
                } else {
                    Thread.yield();
                }
            }
        } finally {
            waiter = null;
        }
        nextFrame = Math.max(nextFrame + frame, System.nanoTime());
    }
}
