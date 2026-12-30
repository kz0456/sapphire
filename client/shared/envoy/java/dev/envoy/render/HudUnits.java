package dev.envoy.render;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * The units the cooldowns are laid out and drawn in.
 *
 * <p>These are HUD units rather than GUI units, so a ring keeps its size in pixels when the GUI scale changes. With
 * Sapphire, they are read from the classes of its HUD and follow its HUD scale setting. Without it, a unit is 2 device
 * pixels, or 4 above GUI scale 4.
 */
public final class HudUnits {
    private static final String SHARED_SPACE = "dev.sui.hud.HudSpace";
    private static final String SHARED_OPTIONS = "dev.sui.config.GlobalOptions";
    private static final String SHARED_MODE = "hudScale";

    public final int displayWidth, displayHeight, guiScale;

    /**
     * The device pixels per unit.
     */
    public final int density;

    /**
     * The GUI units per unit, by which a matrix in GUI units is scaled to draw in these units.
     */
    public final float ratio;

    /**
     * The size of the screen in units.
     *
     * <p>Half a unit is left over in a window with an odd size.
     */
    public final double width, height;
    private final int mode;

    /**
     * Sapphire's HUD classes if they exist, which are the rule for units, the values read from it and the setting.
     */
    private static Constructor<?> sharedSpace;
    private static Field sharedDensity, sharedRatio, sharedWidth, sharedHeight, sharedMode;
    private static HudUnits last;

    static {
        connect(HudUnits.class.getClassLoader());
    }

    private HudUnits(int displayWidth, int displayHeight, int guiScale, int mode, int density, float ratio, double width, double height) {
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.guiScale = guiScale;
        this.mode = mode;
        this.density = density;
        this.ratio = ratio;
        this.width = width;
        this.height = height;
    }

    /**
     * Returns the units for a window of this size in device pixels at this GUI scale.
     */
    public static synchronized HudUnits of(int displayWidth, int displayHeight, int guiScale) {
        int scale = Math.max(1, guiScale);
        int mode = mode();
        HudUnits units = last;
        if (units == null || units.displayWidth != displayWidth || units.displayHeight != displayHeight || units.guiScale != scale || units.mode != mode) {
            units = shared(displayWidth, displayHeight, scale, mode);
            if (units == null) units = own(displayWidth, displayHeight, scale);
            last = units;
        }
        return units;
    }

    /**
     * Whether the units come from Sapphire's HUD.
     */
    public static synchronized boolean shared() {
        return sharedSpace != null;
    }

    /**
     * Returns a length in GUI units, such as a position of the pointer, converted to these units.
     */
    public float fromGui(float guiUnits) {
        return guiUnits * guiScale / density;
    }

    /**
     * Returns a coordinate on the grid of device pixels.
     */
    public float pixel(double value) {
        return (float) ((double) Math.round(value * (double) density) / (double) density);
    }

    private static int mode() {
        if (sharedMode == null) return 0;
        try {
            return sharedMode.getInt(null);
        } catch (ReflectiveOperationException | RuntimeException changed) {
            disconnect();
            return 0;
        }
    }

    private static HudUnits shared(int displayWidth, int displayHeight, int guiScale, int mode) {
        if (sharedSpace == null) return null;
        try {
            Object space = sharedSpace.newInstance(displayWidth, displayHeight, guiScale, mode);
            return new HudUnits(displayWidth, displayHeight, guiScale, mode, sharedDensity.getInt(space), sharedRatio.getFloat(space),
                    sharedWidth.getDouble(space), sharedHeight.getDouble(space));
        } catch (ReflectiveOperationException | RuntimeException changed) {
            disconnect();
            return null;
        }
    }

    private static HudUnits own(int displayWidth, int displayHeight, int guiScale) {
        int density = guiScale > 4 ? 4 : 2;
        return new HudUnits(displayWidth, displayHeight, guiScale, 0, density, (float) density / (float) guiScale,
                (double) displayWidth / (double) density, (double) displayHeight / (double) density);
    }

    /**
     * Look for Sapphire's HUD classes.
     *
     * <p>Without them, or if they do not match, the mod's own rule is used.
     */
    private static synchronized void connect(ClassLoader loader) {
        disconnect();
        try {
            Class<?> space = Class.forName(SHARED_SPACE, false, loader);
            Constructor<?> maker = space.getConstructor(int.class, int.class, int.class, int.class);
            Field density = number(space.getField("density"), int.class), ratio = number(space.getField("ratio"), float.class);
            Field width = number(space.getField("width"), double.class), height = number(space.getField("height"), double.class);
            Field mode = number(Class.forName(SHARED_OPTIONS, true, loader).getField(SHARED_MODE), int.class);
            sharedDensity = density;
            sharedRatio = ratio;
            sharedWidth = width;
            sharedHeight = height;
            sharedMode = mode;
            sharedSpace = maker;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
            disconnect();
        }
    }

    private static Field number(Field field, Class<?> type) throws NoSuchFieldException {
        if (field.getType() != type) throw new NoSuchFieldException(field.getName());
        return field;
    }

    private static synchronized void disconnect() {
        sharedSpace = null;
        sharedDensity = sharedRatio = sharedWidth = sharedHeight = sharedMode = null;
        last = null;
    }
}
