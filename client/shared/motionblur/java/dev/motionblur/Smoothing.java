package dev.motionblur;


public final class Smoothing {
    private Smoothing() { }

    /**
     * Returns the interpolation factor for a value vanilla moves by a fixed {@code rate} towards its target every tick.
     *
     * <p>Frames between ticks are then on that curve instead of the straight line vanilla uses:
     * {@code x(delta) = x0 + (x1 - x0) * (1 - (1 - rate)^delta) / rate}.
     */
    public static float exponentialTickDelta(float tickDelta, float rate) {
        return (1 - (float) Math.pow(1 - rate, tickDelta)) / rate;
    }
}
