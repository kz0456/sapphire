package dev.motionblur;

import dev.sapphire.replay.ReplayState;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Draws the Motion Blur types:
 * <ul>
 *   <li>Phosphor: {@code history = history * w + frame * (1 - w)}, an even smear of the last frames. The weight stops at 0.675,
 *       so it never gets long or mushy</li>
 *   <li>Unity: the world is smeared along the camera's motion ({@link WorldBlur})</li>
 *   <li>Hybrid: Unity for the world and Phosphor for the hand ({@link HandBlur})</li>
 * </ul>
 * Each Phosphor frame uses the selected weight. An optional positive reference frame rate scales it by elapsed time.
 * The
 * unscaled history has ten bits a color. A scaled one lives in 16-bit float textures (rendered into through a
 * framebuffer),
 * because at hundreds of FPS the weight of a new frame is far below 1/255 and an 8-bit history would stop updating
 * (stuck
 * ghosts).
 */
public final class BlurRenderer {
    private static final BlurState STATE = new BlurState();

    /**
     * The state changed by the blend pass, which is much cheaper to save than GL_ALL_ATTRIB_BITS.
     */
    private static final int BLEND_ATTRIB_BITS = GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT
        | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_LIGHTING_BIT
        | GL11.GL_FOG_BIT | GL11.GL_SCISSOR_BIT | GL11.GL_VIEWPORT_BIT;

    private static int sceneTexture;
    private static int historyTexture;
    private static int historyFbo;
    private static int historyFormat;
    private static boolean failed;

    private static int textureWidth = -1;
    private static int textureHeight = -1;
    private static long lastBlendNanos;
    private static EntityPlayerSP lastPlayer;
    private static int lastDimension = Integer.MIN_VALUE;
    private static int dbgFrames, dbgBlends, dbgCaptures;
    private static double dbgWeight;

    /**
     * The seconds every blended frame counts as when above 0, instead of the real time between frames. Used for videos.
     */
    public static volatile double fixedDt;

    /**
     * Whether nothing is blurred regardless of the settings, for videos with their own blur.
     */
    public static volatile boolean suspended;

    /**
     * The samples of the Unity blur in a video, where there is time for the smoothest one.
     */
    private static final int VIDEO_SAMPLES = 32;

    /**
     * Whether the Phosphor blur of this frame was drawn before the hand.
     */
    private static boolean drawnBeforeHand;

    /**
     * The setup of a full screen pass and drawing its quad, shared with {@link HandBlur}.
     */
    static final class Pass {
        private final boolean[] saved = new boolean[4];

        void begin() {
            java.util.Arrays.fill(saved, false);
            beginPass(saved);
        }

        void end() {
            endPass(saved);
        }

        /**
         * Draw a quad over the whole target.
         *
         * @param textureId The texture, or 0 for a plain color if texturing is off.
         */
        void quad(int textureId, float scale, float alpha) {
            if (textureId == 0) {
                GL11.glColor4f(scale, scale, scale, alpha);
                GL11.glBegin(GL11.GL_QUADS);
                GL11.glVertex2f(0.0F, 0.0F);
                GL11.glVertex2f(1.0F, 0.0F);
                GL11.glVertex2f(1.0F, 1.0F);
                GL11.glVertex2f(0.0F, 1.0F);
                GL11.glEnd();
            } else {
                drawQuad(textureId, scale, alpha);
            }
        }
    }

    private static final Pass PASS = new Pass();

    /**
     * Start with a new history, which begins with the next frame.
     */
    public static void reset() {
        release();
    }

    /**
     * Report the time of the blur to Sapphire's profiler, if it exists.
     */
    private static java.lang.invoke.MethodHandle gpuBegin, gpuEnd;
    private static Object gpuPhase;
    private static boolean gpuLooked;

    private static void gpu(boolean begin) {
        try {
            if (!gpuLooked) {
                gpuLooked = true;
                Class<?> profiler = Class.forName("dev.sui.Profiler");
                Class<?> phase = Class.forName("dev.sui.Profiler$GpuPhase");
                gpuPhase = Enum.valueOf((Class) phase, "BLUR");
                java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
                java.lang.invoke.MethodType type = java.lang.invoke.MethodType.methodType(void.class, phase);
                gpuBegin = lookup.findStatic(profiler, "gpuBegin", type);
                gpuEnd = lookup.findStatic(profiler, "gpuEnd", type);
            }
            if (gpuBegin == null) return;
            if (begin) gpuBegin.invoke(gpuPhase); else gpuEnd.invoke(gpuPhase);
        } catch (Throwable t) {
            gpuBegin = null;
        }
    }

    private BlurRenderer() { }

    /**
     * Returns the type to draw.
     *
     * <p>Unity and Hybrid become Phosphor if the renderer does not support them.
     */
    static int type() {
        int type = MotionBlurSettings.type;
        return type != MotionBlurSettings.PHOSPHOR && !WorldBlur.supported() ? MotionBlurSettings.PHOSPHOR : type;
    }

    /**
     * Whether blurring is stopped, as a video export creates its own blur from many pictures.
     */
    private static boolean stopped() {
        return suspended || ReplayState.exporting;
    }

    /**
     * Returns the seconds between two pictures if this is not real time, or 0.
     */
    static double frameSeconds() {
        double replay = ReplayState.frameSeconds;
        return replay > 0 ? replay : fixedDt;
    }

    private static int replayGeneration;

    /**
     * Whether the blur has to start anew afterwards because of a menu, a pause or a video export.
     */
    static boolean paused(Minecraft mc) {
        return stopped() || mc.currentScreen != null && !MotionBlurSettings.blurMenus;
    }

    /**
     * The strength of the Unity blur for this world if it is a picture of a video, regardless of the settings.
     * Otherwise 0.
     */
    private static int video;

    /**
     * Prepare the next world, which belongs to a video export and is blurred like Unity.
     *
     * @param again Whether it is the last picture once more, because that one was not complete.
     * @param cut Whether there is no motion from the picture before.
     * @return False if the renderer cannot do this.
     */
    public static boolean videoWorld(int strength, boolean again, boolean cut) {
        if (!WorldBlur.supported()) return false;
        video = AlphaMath.clamp(strength, 1, 10);
        WorldBlur.again(again);
        if (cut && !again) WorldBlur.reset();
        return true;
    }

    /**
     * Invoked when that world and its hand were drawn.
     */
    public static void videoWorldDone() {
        try {
            WorldBlur.finish(video, VIDEO_SAMPLES);
        } catch (Throwable t) {
            MotionBlur.report("video", t);
        }
        video = 0;
    }

    /**
     * Invoked when the export has ended.
     */
    public static void videoOver() {
        video = 0;
        WorldBlur.release();
    }

    /**
     * Invoked before the world is drawn.
     */
    public static void worldStarts(Minecraft mc) {
        if (!MotionBlurSettings.enabled && video == 0) return;
        drawnBeforeHand = false;
        if (replayGeneration != ReplayState.generation) {
            replayGeneration = ReplayState.generation;
            STATE.clearHistory();
            WorldBlur.reset();
        }
        try {
            if (video == 0 && type() == MotionBlurSettings.PHOSPHOR) return;
            if (video == 0 && paused(mc) || mc.gameSettings.anaglyph) WorldBlur.reset();
            else WorldBlur.begin(mc, WorldBlur.packActive());
        } catch (Throwable t) {
            MotionBlur.report("world", t);
        }
    }

    public static void beforeLook() {
        if (MotionBlurSettings.enabled || video > 0) WorldBlur.beforeLook();
    }

    public static void afterLook(Entity viewer, float partialTicks) {
        if (MotionBlurSettings.enabled || video > 0) WorldBlur.afterLook(viewer, partialTicks);
    }

    /**
     * Invoked when the world was drawn and its depth still exists, before the hand.
     */
    public static void beforeHand(Minecraft mc) {
        if (video > 0) {
            try {
                if (WorldBlur.worldDone() && !MotionBlurSettings.blurHand && !WorldBlur.packActive()) WorldBlur.finish(video, VIDEO_SAMPLES);
            } catch (Throwable t) {
                MotionBlur.report("video", t);
            }
            return;
        }
        if (!MotionBlurSettings.enabled || stopped()) return;
        try {
            // with a shader pack, the picture is only finished after the hand, so both are blurred there
            int type = type();
            if (type != MotionBlurSettings.PHOSPHOR) {
                boolean handToo = type == MotionBlurSettings.UNITY && MotionBlurSettings.blurHand;
                gpu(true);
                if (WorldBlur.worldDone() && !handToo && !WorldBlur.packActive()) WorldBlur.finish();
                gpu(false);
            } else if (!MotionBlurSettings.blurHand && !MotionBlurSettings.handOnly && !WorldBlur.packActive()) {
                drawnBeforeHand = true;
                phosphor(mc);
            }
        } catch (Throwable t) {
            gpu(false);
            MotionBlur.report("world blur", t);
        }
    }

    /**
     * Invoked after the world and its effects were drawn and before the GUI.
     */
    public static void render(Minecraft mc) {
        // this has to cost nothing while the blur is off
        if (!MotionBlurSettings.enabled) return;
        if (ReplayState.active && !ReplayState.scene) return;
        if (stopped()) {
            STATE.clearHistory();
            WorldBlur.reset();
            return;
        }
        try {
            int type = type();
            if (type != MotionBlurSettings.PHOSPHOR) {
                gpu(true);
                WorldBlur.finish();
                gpu(false);
            }
            if (type == MotionBlurSettings.PHOSPHOR && !drawnBeforeHand
                || type == MotionBlurSettings.HYBRID && !WorldBlur.packActive()) phosphor(mc);
            drawnBeforeHand = false;
        } catch (Throwable t) {
            gpu(false);
            MotionBlur.report("render", t);
        }
    }

    /**
     * Draw one frame of the Phosphor blur, either of the whole picture or of the hand's own layer.
     */
    private static void phosphor(Minecraft mc) {
        try {
            boolean hand = HandBlur.selected();
            // a config that loads as enabled never runs enabledChanged(), so keep the state in step with the settings
            // here
            STATE.setEnabled(true);
            if (MotionBlurSettings.level <= 0) {
                STATE.clearHistory();
                return;
            }
            EntityPlayerSP player = mc.thePlayer;
            if (player != lastPlayer || (player != null && player.dimension != lastDimension)) {
                STATE.clearHistory();
                lastPlayer = player;
                lastDimension = player == null ? Integer.MIN_VALUE : player.dimension;
            }
            // the layer of the hand has to be drawn over every frame, or the hand would flicker
            int skip = hand ? 1 : AlphaMath.clamp(MotionBlurSettings.frameSkip, 1, 10);
            BlurState.Action action = STATE.next(
                mc.displayWidth, mc.displayHeight, mc.theWorld, !paused(mc), skip);
            dbgFrames++;
            gpu(true);
            if (action == BlurState.Action.CAPTURE) {
                dbgCaptures++;
                if (hand) HandBlur.composite(mc.displayWidth, mc.displayHeight, 0f, true, PASS);
                else process(mc.displayWidth, mc.displayHeight, 0f, true);
                lastBlendNanos = System.nanoTime();
            } else if (action == BlurState.Action.BLEND) {
                long now = System.nanoTime();
                int ref = MotionBlurSettings.referenceFps;
                // a blend stands for every frame since the last one, so with "Blend every Nth frame" it is N frames.
                // this is also true if a replay sets the time between its pictures
                double fixed = frameSeconds();
                double dt = fixed > 0 ? fixed * skip
                    : lastBlendNanos == 0L ? AlphaMath.referenceDt(ref, skip) : (now - lastBlendNanos) / 1_000_000_000.0;
                lastBlendNanos = now;
                float keep = (float) AlphaMath.retention(AlphaMath.frameWeight(MotionBlurSettings.level), dt, ref);
                dbgBlends++;
                dbgWeight += keep;
                if (hand) HandBlur.composite(mc.displayWidth, mc.displayHeight, keep, false, PASS);
                else process(mc.displayWidth, mc.displayHeight, keep, false);
            }
            gpu(false);
            if (dbgFrames >= 600) debugReport(mc);
        } catch (Throwable t) {
            gpu(false);
            MotionBlur.report("render", t);
        }
    }

    /**
     * Write how many frames were blended if config/motionblur-debug exists.
     */
    private static void debugReport(Minecraft mc) {
        try {
            java.io.File marker = new java.io.File(mc.mcDataDir, "config/motionblur-debug");
            if (marker.exists()) {
                String line = String.format(java.util.Locale.ROOT,
                    "frames=%d captures=%d blends=%d avgKeep=%.4f level=%d type=%d%n",
                    dbgFrames, dbgCaptures, dbgBlends, dbgBlends == 0 ? 0.0 : dbgWeight / dbgBlends,
                    MotionBlurSettings.level, MotionBlurSettings.type);
                java.nio.file.Files.write(new java.io.File(mc.mcDataDir, "config/motionblur-debug.log").toPath(),
                    line.getBytes("UTF-8"), java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
            }
        } catch (Throwable ignored) { }
        dbgFrames = 0; dbgBlends = 0; dbgCaptures = 0; dbgWeight = 0.0;
    }

    public static void enabledChanged(boolean enabled) {
        STATE.setEnabled(enabled);
        lastBlendNanos = 0L;
        lastPlayer = null;
        lastDimension = Integer.MIN_VALUE;
        if (!enabled) release();
    }

    public static void release() {
        STATE.setEnabled(false);
        HandBlur.release();
        WorldBlur.release();
        deleteFbo();
        textureWidth = -1;
        textureHeight = -1;
        lastBlendNanos = 0L;
    }

    private static void process(int width, int height, float keep, boolean first) {
        int format = historyFormat();
        if (historyFbo != 0 && format != historyFormat) first = true;
        if (ensureFbo(width, height, format)) blendPass(width, height, keep, first);
    }

    /**
     * Returns the format of the history.
     *
     * <p>With at least 0.3 of each new frame, a history with ten bits always gets within 2/1023 of the picture, which is
     * less than one step of the screen. Weights scaled by the frame time need floats.
     */
    private static int historyFormat() {
        return MotionBlurSettings.referenceFps == AlphaMath.UNSCALED ? GL11.GL_RGB10_A2 : GL30.GL_RGBA16F;
    }

    private static boolean ensureFbo(int width, int height, int format) {
        if (failed) return false;
        if (historyFbo != 0 && width == textureWidth && height == textureHeight && format == historyFormat) return true;
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        try {
            deleteFbo();
            historyFormat = format;
            sceneTexture = makeTexture(width, height, GL11.GL_RGBA8, GL11.GL_UNSIGNED_BYTE);
            historyTexture = makeTexture(width, height, format, GL11.GL_FLOAT);
            historyFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, historyFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, historyTexture, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                failed = true;
                deleteFbo();
                MotionBlur.report("history framebuffer incomplete (status " + status + ")", null);
                return false;
            }
            textureWidth = width;
            textureHeight = height;
            return true;
        } catch (Throwable t) {
            failed = true;
            deleteFbo();
            MotionBlur.report("history unavailable", t);
            return false;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private static int makeTexture(int width, int height, int internalFormat, int type) {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, width, height, 0,
            GL11.GL_RGBA, type, (ByteBuffer) null);
        return id;
    }

    private static void deleteFbo() {
        try {
            if (historyFbo != 0) GL30.glDeleteFramebuffers(historyFbo);
        } catch (Throwable ignored) { }
        historyFbo = 0;
        if (historyTexture != 0) GL11.glDeleteTextures(historyTexture);
        historyTexture = 0;
        if (sceneTexture != 0) GL11.glDeleteTextures(sceneTexture);
        sceneTexture = 0;
    }

    /**
     * The renderer's blur shader, which takes the opacity from the quad instead of the picture.
     */
    private static final class BlurProgram {
        private static final MethodHandle PROGRAM, PARAMETERS;
        private static boolean failed;
        static final int SCENE = 1, HISTORY = 2, END = 0;

        static {
            MethodHandle program = null, parameters = null;
            try {
                Class<?> gl = Class.forName("yt.ren.astatine.render.GL");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                program = lookup.findStatic(gl, "program", MethodType.methodType(void.class, int.class));
                parameters = lookup.findStatic(gl, "programParameters",
                        MethodType.methodType(void.class, float.class, float.class, float.class));
            } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
                program = null;
            }
            PROGRAM = program;
            PARAMETERS = parameters;
        }

        static boolean select(int pass) {
            if (PROGRAM == null || failed) return false;
            if (pass == SCENE && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return false;
            try {
                if (pass == END) PROGRAM.invokeExact(0);
                PARAMETERS.invokeExact(0f, 0f, (float) pass);
                if (pass == SCENE) PROGRAM.invokeExact(2);
                return true;
            } catch (Throwable error) {
                failed = true;
                GL20.glUseProgram(0);
                try {
                    PARAMETERS.invokeExact(0f, 0f, 0f);
                } catch (Throwable resetError) {
                    if (error != resetError) error.addSuppressed(resetError);
                }
                MotionBlur.LOG.warn("Motion Blur is falling back to the alpha clear", error);
                return false;
            }
        }
    }

    /**
     * Copy the frame, blend it into the history and show the history.
     */
    private static void blendPass(int width, int height, float keep, boolean first) {
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        boolean[] saved = new boolean[4];
        boolean optimized = false;
        try {
            beginPass(saved);
            optimized = BlurProgram.select(BlurProgram.SCENE);
            if (!optimized) forceOpaque();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTexture);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            // history = history * keep + frame * (1 - keep), where the first frame only fills the history
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, historyFbo);
            GL11.glViewport(0, 0, width, height);
            if (first) {
                GL11.glDisable(GL11.GL_BLEND);
                drawQuad(sceneTexture, 1.0F, 1.0F);
            } else {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                drawQuad(sceneTexture, 1.0F, 1.0F - keep);
            }
            // show the history
            if (optimized) BlurProgram.select(BlurProgram.HISTORY);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glViewport(0, 0, width, height);
            GL11.glDisable(GL11.GL_BLEND);
            drawQuad(historyTexture, 1.0F, 1.0F);
        } finally {
            try {
                if (optimized) BlurProgram.select(BlurProgram.END);
            } finally {
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
                endPass(saved);
            }
        }
    }

    /**
     * Set the alpha of the whole screen to 1 without changing its colors.
     *
     * <p>The sky and other things drawn without writing alpha leave it at 0. The weights of the blend use the alpha of the
     * copied frame, so these pixels would never update. The color state has to be saved.
     */
    private static void forceOpaque() {
        GL11.glColorMask(false, false, false, true);
        GL11.glClearColor(0f, 0f, 0f, 1f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glColorMask(true, true, true, true);
    }

    private static void beginPass(boolean[] saved) {
        GL11.glPushAttrib(BLEND_ATTRIB_BITS);
        saved[0] = true;
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        saved[1] = true;
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, 1.0, 0.0, 1.0, -1.0, 1.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        saved[2] = true;
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glPushMatrix();
        saved[3] = true;
        GL11.glLoadIdentity();
        quadState();
    }

    private static void endPass(boolean[] saved) {
        if (saved[3]) { GL11.glMatrixMode(GL11.GL_TEXTURE); GL11.glPopMatrix(); }
        if (saved[2]) { GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix(); }
        if (saved[1]) { GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix(); }
        if (saved[0]) GL11.glPopAttrib();
    }

    private static void quadState() {
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColorMask(true, true, true, true);
    }

    /**
     * Draw a texture over the whole target.
     *
     * @param scale Multiplies the color.
     * @param alpha The opacity.
     */
    private static void drawQuad(int textureId, float scale, float alpha) {
        GL11.glColor4f(scale, scale, scale, alpha);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F); GL11.glVertex2f(0.0F, 0.0F);
        GL11.glTexCoord2f(1.0F, 0.0F); GL11.glVertex2f(1.0F, 0.0F);
        GL11.glTexCoord2f(1.0F, 1.0F); GL11.glVertex2f(1.0F, 1.0F);
        GL11.glTexCoord2f(0.0F, 1.0F); GL11.glVertex2f(0.0F, 1.0F);
        GL11.glEnd();
    }
}
