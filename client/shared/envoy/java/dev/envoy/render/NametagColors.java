package dev.envoy.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Lets nametags keep their colors under Color Grading if the player wants this.
 *
 * <p>Uses {@code FinalPicture} of Sapphire's renderer.
 */
final class NametagColors {
    private static final MethodHandle MARK = find();

    private NametagColors() {}

    private static MethodHandle find() {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.render.FinalPicture"), "nametag",
                    MethodType.methodType(void.class, boolean.class));
        } catch (Throwable missing) {
            return null;
        }
    }

    /**
     * Invoked before (true) and after (false) nametags are drawn.
     */
    static void mark(boolean begin) {
        if (MARK == null) return;
        try {
            MARK.invokeExact(begin);
        } catch (Throwable error) {
            dev.envoy.Envoy.problem("nametag colors", error);
        }
    }
}
