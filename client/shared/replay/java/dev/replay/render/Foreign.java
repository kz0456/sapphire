package dev.replay.render;

import dev.sapphire.replay.ReplayState;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Sapphire's other modules as seen from a replay picture.
 *
 * <p>Any of them may be missing. Must be called on the client thread.
 */
public final class Foreign {
  private static final Field BLUR = flag("dev.motionblur.MotionBlurSettings", "enabled");
  private static final Field LIGHTS = flag("dev.fullbright.DynamicLights", "enabled"), BRIGHT = flag("dev.fullbright.Fullbright", "enabled"),
      RELIGHT = flag("dev.fullbright.Fullbright$LightmapRefresh", "request");
  private static final Method UNITY = unity("videoWorld", int.class, boolean.class, boolean.class);
  private static final Method UNITY_DONE = unity("videoWorldDone"), UNITY_OVER = unity("videoOver");
  private static final Method PAINT = renderer("paint", int[].class), UNPAINT = renderer("unpaint");
  private static boolean looked;
  private static Object timer;
  private static Object counter;
  private static Field seconds;
  private static Field step;
  private static MethodHandle count;

  private Foreign() {}

  private static Field flag(String type, String name) {
    try {
      Field field = Class.forName(type).getField(name);
      return field.getType() == boolean.class ? field : null;
    } catch (ReflectiveOperationException | LinkageError e) {
      return null;
    }
  }

  private static Method unity(String name, Class<?>... parameters) {
    try {
      return Class.forName("dev.motionblur.BlurRenderer").getMethod(name, parameters);
    } catch (ReflectiveOperationException | LinkageError e) {
      return null;
    }
  }

  private static Method renderer(String name, Class<?>... parameters) {
    try {
      return Class.forName("yt.ren.astatine.render.FinalPicture").getMethod(name, parameters);
    } catch (ReflectiveOperationException | LinkageError e) {
      return null;
    }
  }

  private static boolean call(Method method, Object... arguments) {
    if (method == null) return false;
    try {
      return !Boolean.FALSE.equals(method.invoke(null, arguments));
    } catch (ReflectiveOperationException e) {
      return false;
    }
  }

  /**
   * Apply Motion Blur's Unity blur at this strength to the next world, which is a picture of a video.
   *
   * @param again Whether this is the same picture once more, because it was not complete.
   * @param cut Whether nothing leads here from the picture before.
   * @return Whether this renderer can do it.
   */
  public static boolean unity(int strength, boolean again, boolean cut) {
    return call(UNITY, strength, again, cut);
  }

  /**
   * Invoked when that world and the hand were drawn.
   */
  public static void unityDone() {
    call(UNITY_DONE);
  }

  /**
   * Invoked when the video is over.
   */
  public static void unityOver() {
    call(UNITY_OVER);
  }

  /**
   * Paint everything drawn into the bound picture in the colors of Color Grading, except for what keeps its own.
   *
   * @param values The mod's sliders, followed by 1 if nametags and 2 if hurt players keep their colors.
   * @return False if the picture stays plain.
   */
  public static boolean paint(int[] values) {
    return call(PAINT, (Object) values);
  }

  /**
   * Invoked when that picture was drawn.
   */
  public static void unpaint() {
    call(UNPAINT);
  }

  /**
   * Switch the Motion Blur module, which draws into the live picture.
   *
   * @return Whether it was on.
   */
  public static boolean motionBlur(boolean on) {
    return flip(BLUR, on);
  }

  private static boolean flip(Field flag, boolean on) {
    if (flag == null) return false;
    try {
      boolean before = flag.getBoolean(null);
      if (before != on) flag.setBoolean(null, on);
      return before;
    } catch (IllegalAccessException e) {
      return false;
    }
  }

  /**
   * Returns whether the Lighting mod has its dynamic lights on.
   */
  public static boolean dynamicLights() {
    try {
      return LIGHTS != null && LIGHTS.getBoolean(null);
    } catch (IllegalAccessException e) {
      return false;
    }
  }

  /**
   * Switch the dynamic lights of the Lighting mod. Nothing shows of them while it draws everything at full light, so that
   * goes off with them on.
   *
   * @return What to give back.
   */
  public static boolean[] lendLights(boolean on) {
    boolean lights = flip(LIGHTS, on);
    return new boolean[] {lights, on && bright(false)};
  }

  public static void returnLights(boolean[] saved) {
    if (saved == null) return;
    flip(LIGHTS, saved[0]);
    if (saved[1]) bright(true);
  }

  private static boolean bright(boolean on) {
    boolean before = flip(BRIGHT, on);
    if (before != on) flip(RELIGHT, true);
    return before;
  }

  /**
   * Lend the replay's clock to the shader pack, which otherwise animates by its own timer.
   *
   * @return What to give back, or null for nothing.
   */
  public static float[] lendShaderClock() {
    if (!ReplayState.active || !findShaderClock()) return null;
    try {
      float[] saved = {seconds.getFloat(timer), step.getFloat(timer)};
      seconds.setFloat(timer, (float) (ReplayState.clockNanos / 1e9 % 3600));
      step.setFloat(timer, (float) ReplayState.frameSeconds);
      count.invoke(counter);
      return saved;
    } catch (Throwable e) {
      count = null;
      return null;
    }
  }

  public static void returnShaderClock(float[] saved) {
    if (saved == null || count == null) return;
    try {
      seconds.setFloat(timer, saved[0]);
      step.setFloat(timer, saved[1]);
    } catch (IllegalAccessException e) {
      count = null;
    }
  }

  private static boolean findShaderClock() {
    if (looked) return count != null;
    looked = true;
    try {
      Class<?> uniforms = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms");
      timer = uniforms.getField("TIMER").get(null);
      counter = uniforms.getField("COUNTER").get(null);
      seconds = timer.getClass().getDeclaredField("frameTimeCounter");
      step = timer.getClass().getDeclaredField("lastFrameTime");
      seconds.setAccessible(true);
      step.setAccessible(true);
      count = MethodHandles.publicLookup().findVirtual(counter.getClass(), "beginFrame",
          MethodType.methodType(void.class));
    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
      count = null;
    }
    return count != null;
  }
}
