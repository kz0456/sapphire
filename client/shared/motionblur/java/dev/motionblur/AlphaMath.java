package dev.motionblur;

/**
 * Calculates the weights of the motion blur.
 *
 * <p>Uses no Minecraft classes, so it can be tested on its own.
 */
public final class AlphaMath {
    /**
     * The frame rate at which a weight is applied as it is, once per frame.
     *
     * <p>At other frame rates, the weight is scaled so that fading takes the same time. Set by "referenceFps" in
     * config/motionblur.json.
     */
    public static final int DEFAULT_REFERENCE_FPS = 240;
    public static final int MIN_REFERENCE_FPS = 60;
    public static final int MAX_REFERENCE_FPS = 1000;

    /**
     * Use the weight in every frame without scaling it by the elapsed time.
     */
    public static final int UNSCALED = 0;
    public static final double MAX_EFFECTIVE_ALPHA = 0.999;
    public static final double MAX_DT = 0.25;
    public static final double MIN_DT = 0.0001;

    /**
     * The largest share of the previous frame that is kept, which limits the length of the trail.
     */
    public static final double MAX_WEIGHT = 0.675;

    private AlphaMath() { }

    /**
     * Returns how much of the previous blurred frame is kept when a new one is blended in.
     *
     * <p>This is {@code 0.95 * strength / 10} for a strength of 1 to 10 (0 is off), up to 0.675. It applies at the
     * reference frame rate, and {@link #retention} scales it to the real time.
     */
    public static double frameWeight(int strength) {
        return Math.min(MAX_WEIGHT, 0.95 * clamp(strength, 0, 10) / 10.0);
    }

    /**
     * Returns {@code weight^(dt * referenceFps)}, the share kept per blended frame so that fading takes the same time
     * at any frame rate.
     *
     * <p>This is always the weight itself with {@link #UNSCALED}.
     */
    public static double retention(double weight, double dtSeconds, int referenceFps) {
        double safeWeight = clamp(weight, 0.0, 0.99);
        if (referenceFps == UNSCALED) return safeWeight;
        double safeDt = clamp(dtSeconds, MIN_DT, MAX_DT);
        return Math.min(MAX_EFFECTIVE_ALPHA, Math.pow(safeWeight, safeDt * referenceFps(referenceFps)));
    }

    /**
     * Returns the reference frame rate, limited to 60 to 1000.
     */
    public static int referenceFps(int fps) {
        return clamp(fps, MIN_REFERENCE_FPS, MAX_REFERENCE_FPS);
    }

    /**
     * Returns the reference frame rate as saved in the config.
     *
     * <p>{@link #UNSCALED} stays, and anything else is limited to 60 to 1000.
     */
    public static int configuredReference(int fps) {
        return fps == UNSCALED ? UNSCALED : referenceFps(fps);
    }

    /**
     * Returns the seconds a blended frame stands for if no real time is known.
     */
    public static double referenceDt(int referenceFps, int frameSkip) {
        return clamp(frameSkip, 1, 10) / (double) referenceFps(referenceFps);
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
