package dev.motionblur;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Draws the Unity blur, which blurs each pixel along the motion of the camera using the depth of the world. See
 * {@link CameraMotion}.
 *
 * <p>This needs Sapphire's renderer. A shader pack draws the world into its own buffers, so the blur only follows turning
 * and zoom there.
 */
final class WorldBlur {
    private static final CameraMotion CAMERA = new CameraMotion(), BEFORE = new CameraMotion();
    private static final FloatBuffer BUFFER = BufferUtils.createFloatBuffer(16);
    private static final float[] PROJECTION = new float[16], SHAKE = new float[16], VIEW = new float[16];
    private static final float[] MOTION = new float[CameraMotion.SIZE];

    /**
     * Whether the world of this frame is drawn for the blur, and whether its depth can be read.
     */
    private static boolean drawing, depth;
    private static boolean looked;
    private static double x, y, z;

    /**
     * Whether the camera moves and the picture still has to be blurred.
     */
    private static boolean waiting;
    private static boolean again;

    /**
     * What the renderer keeps for the blur, which is nothing, a copy of the picture or also the depth of the world.
     */
    private static int held;

    /**
     * When this world and the one before it started.
     *
     * <p>The camera is where it was at that time, no matter how long drawing takes.
     */
    private static long startNanos, lastNanos;
    private static int frame;
    private static Object lastWorld, lastView;
    private static int lastPerspective, lastWidth, lastHeight;

    private WorldBlur() { }

    /**
     * Calls the renderer by reflection.
     */
    private static final class Renderer {
        static final MethodHandle DEPTH, BLUR, PACK;

        static {
            MethodHandle depth = null, blur = null, pack = null;
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> gl = Class.forName("yt.ren.astatine.render.GL");
                depth = lookup.findStatic(gl, "worldDepth", MethodType.methodType(void.class, int.class));
                blur = lookup.findStatic(gl, "motionBlur", MethodType.methodType(void.class, float[].class));
                pack = lookup.findStatic(Class.forName("yt.ren.astatine.shaderpack.ShaderpackApi"), "active",
                    MethodType.methodType(boolean.class));
            } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
                if (pack == null && blur != null) MotionBlur.LOG.warn("Shader packs are not visible to Motion Blur", unavailable);
                else MotionBlur.LOG.warn("The renderer has no camera motion blur, Phosphor is used instead", unavailable);
            }
            DEPTH = depth;
            BLUR = blur;
            PACK = pack;
        }
    }

    static boolean supported() {
        return Renderer.BLUR != null;
    }

    static boolean packActive() {
        if (Renderer.PACK == null) return false;
        try {
            return (boolean) Renderer.PACK.invokeExact();
        } catch (Throwable error) {
            throw new IllegalStateException(error);
        }
    }

    private static void worldDepth(int step) {
        try {
            Renderer.DEPTH.invokeExact(step);
        } catch (Throwable error) {
            throw new IllegalStateException(error);
        }
    }

    /**
     * Invoked when the world starts.
     */
    static void begin(Minecraft mc, boolean pack) {
        startNanos = System.nanoTime();
        waiting = looked = false;
        drawing = true;
        depth = !pack;
        if (pack && held == 2) free();
        held = pack ? 1 : 2;
        if (depth) worldDepth(1);
    }

    /**
     * Invoked when the view matrix has view bobbing, but not the direction of the camera.
     */
    static void beforeLook() {
        if (!drawing) return;
        read(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        read(GL11.GL_MODELVIEW_MATRIX, SHAKE);
    }

    /**
     * Invoked when the view matrix is complete. It is relative to where the viewer is drawn.
     */
    static void afterLook(Entity viewer, float partialTicks) {
        if (!drawing || viewer == null) return;
        read(GL11.GL_MODELVIEW_MATRIX, VIEW);
        x = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * partialTicks;
        y = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * partialTicks;
        z = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * partialTicks;
        looked = true;
        Minecraft mc = Minecraft.getMinecraft();
        int perspective = mc.gameSettings.thirdPersonView;
        if (viewer != lastView || mc.theWorld != lastWorld || perspective != lastPerspective
            || mc.displayWidth != lastWidth || mc.displayHeight != lastHeight) {
            lastView = viewer;
            lastWorld = mc.theWorld;
            lastPerspective = perspective;
            lastWidth = mc.displayWidth;
            lastHeight = mc.displayHeight;
            CAMERA.reset();
        }
    }

    private static void read(int name, float[] out) {
        BUFFER.clear();
        GL11.glGetFloat(name, BUFFER);
        BUFFER.get(out);
    }

    /**
     * Set whether the next world is the last one once more, in which case the camera did not move in between.
     */
    static void again(boolean same) {
        again = same;
    }

    /**
     * Invoked when the world is done and before the hand.
     *
     * @return Whether the picture has to be blurred by {@link #finish}, either now or after the hand.
     */
    static boolean worldDone() {
        if (!drawing) return false;
        drawing = false;
        double fixed = BlurRenderer.frameSeconds();
        double seconds = fixed > 0 ? fixed : (startNanos - lastNanos) / 1e9;
        lastNanos = startNanos;
        if (!looked) {
            CAMERA.reset();
            return false;
        }
        if (again) CAMERA.copyFrom(BEFORE);
        else if (fixed > 0) BEFORE.copyFrom(CAMERA);
        again = false;
        // while standing still, the picture is not changed and nothing has to be read
        if (!CAMERA.frame(PROJECTION, SHAKE, VIEW, x, y, z, seconds)) return false;
        if (depth) worldDepth(0);
        waiting = true;
        return true;
    }

    /**
     * Blur what is on the screen, once per frame.
     */
    static void finish() {
        finish(MotionBlurSettings.unityStrength, MotionBlurSettings.samples);
    }

    static void finish(int strength, int samples) {
        if (!waiting) return;
        waiting = false;
        frame = frame + 1 & 63;
        CAMERA.write(strength, samples, frame * 5.588238F, depth, MOTION);
        try {
            Renderer.BLUR.invokeExact(MOTION);
        } catch (Throwable error) {
            throw new IllegalStateException(error);
        }
    }

    /**
     * Start the next frame without motion.
     */
    static void reset() {
        drawing = waiting = false;
        CAMERA.reset();
    }

    /**
     * Release everything kept for the blur.
     */
    static void release() {
        reset();
        lastWorld = lastView = null;
        if (held != 0) free();
    }

    private static void free() {
        held = 0;
        worldDepth(-1);
    }
}
