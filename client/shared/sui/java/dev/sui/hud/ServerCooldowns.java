package dev.sui.hud;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import net.minecraft.item.ItemStack;

/**
 * The cooldowns sent by the server through Apollo.
 *
 * <p>They are read from Envoy's {@code CooldownState}, so that the Cooldowns card can draw them in its own HUD box. There
 * are none without Envoy.
 */
public final class ServerCooldowns {
  private static final String STATE = "dev.envoy.module.cooldown.CooldownState";
  private static final String SETTINGS = "dev.envoy.EnvoySettings";

  private static boolean resolved, broken;
  private static Method active, remainingMillis, remainingFraction;
  private static Field icon, start, end, edge, text;

  private ServerCooldowns() {}

  /**
   * Stop Envoy from drawing the cooldowns, as Sapphire draws them where the Cooldowns card is.
   */
  public static void takeOver() {
    try {
      Class.forName(SETTINGS, true, ServerCooldowns.class.getClassLoader()).getField("cooldownsHosted").setBoolean(null, true);
    } catch (Throwable ignored) {
      // Envoy is not installed, or is an older build that draws them itself
    }
  }

  /**
   * Returns the running server cooldowns from oldest to newest. Empty without Envoy.
   */
  public static List<?> active() {
    if (!resolve()) return Collections.emptyList();
    try {
      return (List<?>) active.invoke(null);
    } catch (Throwable error) {
      broken = true;
      return Collections.emptyList();
    }
  }

  public static ItemStack icon(Object entry) { return (ItemStack) get(icon, entry); }

  public static long remainingMillis(Object entry) {
    try { return (Long) remainingMillis.invoke(entry); } catch (Throwable error) { return 0; }
  }

  public static float remainingFraction(Object entry) {
    try { return (Float) remainingFraction.invoke(entry); } catch (Throwable error) { return 0; }
  }

  /**
   * Returns the server's color for the arc that is left. The methods below return those of the track, the edges and the
   * time.
   */
  public static int ringColor(Object entry) { return color(start, entry); }
  public static int trackColor(Object entry) { return color(end, entry); }
  public static int edgeColor(Object entry) { return color(edge, entry); }
  public static int textColor(Object entry) { return color(text, entry); }

  private static int color(Field field, Object entry) {
    Object value = get(field, entry);
    return value instanceof Integer ? (Integer) value : 0xFFFFFFFF;
  }

  private static Object get(Field field, Object entry) {
    try { return field.get(entry); } catch (Throwable error) { return null; }
  }

  private static boolean resolve() {
    if (resolved) return !broken;
    resolved = true;
    try {
      ClassLoader loader = ServerCooldowns.class.getClassLoader();
      Class<?> state = Class.forName(STATE, true, loader);
      Class<?> entry = Class.forName(STATE + "$Entry", true, loader);
      active = state.getMethod("active");
      remainingMillis = entry.getMethod("remainingMillis");
      remainingFraction = entry.getMethod("remainingFraction");
      icon = entry.getField("icon");
      start = entry.getField("circleStartArgb");
      end = entry.getField("circleEndArgb");
      edge = entry.getField("circleEdgeArgb");
      text = entry.getField("textArgb");
    } catch (Throwable error) {
      broken = true;
    }
    return !broken;
  }
}
