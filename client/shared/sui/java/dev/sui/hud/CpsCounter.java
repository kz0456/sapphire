package dev.sui.hud;

/**
 * Counts the clicks within the last second, including the exact boundary.
 */
public final class CpsCounter {
    private long[] clicks;
    private int first, size;
    private long lastClick;

    public CpsCounter(int capacity) {
        clicks = new long[Math.max(1, capacity)];
    }

    public void click(long now) {
        expire(now);
        if (size == clicks.length) {
            long[] larger = new long[size * 2];
            System.arraycopy(clicks, first, larger, 0, size - first);
            System.arraycopy(clicks, 0, larger, size - first, first);
            clicks = larger;
            first = 0;
        }
        clicks[(first + size) % clicks.length] = now;
        lastClick = now;
        size++;
    }

    public int count(long now) {
        expire(now);
        return size;
    }

    public void clear() { size = 0; }

    private void expire(long now) {
        // a correction of the system clock must not keep old clicks active until the clock catches up
        if (now < lastClick) size = 0;
        while (size > 0 && clicks[first] < now - 1000L) {
            first = (first + 1) % clicks.length;
            size--;
        }
    }
}
