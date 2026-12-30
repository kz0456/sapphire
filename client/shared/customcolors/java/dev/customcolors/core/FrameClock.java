package dev.customcolors.core;

/**
 * Advances through an animation by one call per client tick.
 */
public final class FrameClock {
    private final int[] frames;
    private final int[] ticks;
    private int step;
    private int elapsed;

    public FrameClock(int[] frames, int[] ticks) {
        this.frames = frames;
        this.ticks = ticks;
    }

    /**
     * Advance by one tick.
     *
     * @return Whether the step changed.
     */
    public boolean tick() {
        if (frames.length <= 1) {
            return false;
        }
        elapsed++;
        if (elapsed < ticks[step]) {
            return false;
        }
        elapsed = 0;
        step = (step + 1) % frames.length;
        return true;
    }

    public int frame() {
        return frames[step];
    }

    public int step() {
        return step;
    }
}
