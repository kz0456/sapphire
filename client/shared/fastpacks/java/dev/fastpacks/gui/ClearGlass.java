package dev.fastpacks.gui;

import dev.fastpacks.FastPacks;

/**
 * Provides the transparent background of the pack screen, which uses Sapphire's saved video setting if available.
 */
final class ClearGlass {
    private ClearGlass() {}

    static int mode() {
        try {
            return Class.forName("dev.sui.config.GlobalOptions").getField("clearGlass").getInt(null);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return -1;
        }
    }

    /**
     * Switch it off, or back to the last mode that was on. This is Regular at first.
     */
    static void toggle() {
        int mode = mode();
        if (mode > 0) lastOn = mode;
        set(mode > 0 ? 0 : lastOn);
    }

    private static int lastOn = 1;

    private static void set(int mode) {
        try {
            Class.forName("dev.sui.config.PerfOptions").getMethod("setClearGlass", int.class).invoke(null, mode);
        } catch (ReflectiveOperationException | LinkageError failure) {
            FastPacks.reportOnce("clear glass", failure);
        }
    }
}
