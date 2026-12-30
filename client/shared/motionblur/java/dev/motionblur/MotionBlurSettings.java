package dev.motionblur;

/**
 * The settings read by the renderer, the key binding, the config file and Sapphire's menu.
 */
public final class MotionBlurSettings {
    /**
     * This is volatile and comes first, as the render hook only reads this while the blur is off.
     */
    public static volatile boolean enabled;
    public static final int PHOSPHOR = 0, UNITY = 1, HYBRID = 2;

    /**
     * The type of blur, see {@link BlurRenderer}.
     */
    public static volatile int type = PHOSPHOR;

    /**
     * The strength of Phosphor from 1 (faint) to 10 (long trail), where 0 is off.
     */
    public static volatile int level = 5;
    public static volatile boolean blurMenus = true;
    public static volatile int frameSkip = 1;
    public static volatile int toggleKey;

    /**
     * The strength of Unity from 1 to 10, see {@link CameraMotion}.
     */
    public static volatile int unityStrength = 3;

    /**
     * The most samples per pixel in the Unity blur.
     */
    public static volatile int samples = 8;

    /**
     * Whether Phosphor and Unity also blur the hand.
     */
    public static volatile boolean blurHand = true;

    public static volatile boolean smoothSwings = true;
    public static volatile boolean smoothFov = true;
    public static volatile boolean smoothHandSway = true;

    /**
     * Whether Phosphor only blurs the hand and held item, see {@link HandBlur}.
     */
    public static volatile boolean handOnly;

    /**
     * The frame rate at which a weight applies unscaled, from 60 to 1000. It is never scaled with 0, see
     * {@link AlphaMath}.
     */
    public static volatile int referenceFps = AlphaMath.UNSCALED;

    private MotionBlurSettings() { }

    public static MotionBlurConfig.Data snapshot() {
        MotionBlurConfig.Data data = new MotionBlurConfig.Data();
        data.enabled = enabled;
        data.level = level;
        data.blurMenus = blurMenus;
        data.frameSkip = frameSkip;
        data.toggleKey = toggleKey;
        data.type = type;
        data.unityStrength = unityStrength;
        data.samples = samples;
        data.blurHand = blurHand;
        data.smoothSwings = smoothSwings;
        data.smoothFov = smoothFov;
        data.smoothHandSway = smoothHandSway;
        data.handOnly = handOnly;
        data.referenceFps = referenceFps;
        data.sanitize();
        return data;
    }

    public static void apply(MotionBlurConfig.Data data) {
        data.sanitize();
        level = data.level;
        blurMenus = data.blurMenus;
        frameSkip = data.frameSkip;
        toggleKey = data.toggleKey;
        type = data.type;
        unityStrength = data.unityStrength;
        samples = data.samples;
        blurHand = data.blurHand;
        smoothSwings = data.smoothSwings;
        smoothFov = data.smoothFov;
        smoothHandSway = data.smoothHandSway;
        handOnly = data.handOnly;
        referenceFps = data.referenceFps;
        MotionBlur.setEnabled(data.enabled);
    }
}
