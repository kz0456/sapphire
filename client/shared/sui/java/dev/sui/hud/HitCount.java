package dev.sui.hud;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * What the Combo and Reach modules know about the player's attacks.
 *
 * <p>An attack is a left click on an entity. It landed if the server shows that entity taking damage in the tick of the
 * click or within the few after it, which is the hit window. Clicks that miss or hit an invulnerable target count for
 * nothing. Uses no game classes, as the modules update it once per tick.
 */
public final class HitCount {
  /**
   * The usual hit window, in ticks after the tick of the click.
   */
  public static final int CONFIRM_TICKS = 4;

  /**
   * The ticks without an attack after which the reach returns to 0, which is five seconds.
   */
  public static final int REACH_IDLE_TICKS = 100;

  /**
   * The default format of a module that shows one number.
   */
  public static final String USUAL_FORMAT = "{value} {label}";

  /**
   * What replaces the number of a combo of zero in the usual format, which then reads "No Combo".
   */
  public static final String NO_COMBO = "No";

  /**
   * The formatter for every reach text. Only used under its own lock.
   */
  private static final DecimalFormat BLOCKS = new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH));

  private int combo, pending, idle;
  private double pendingReach, reach;

  /**
   * The reach {@link #reachText} was created for, and the text.
   */
  private double textFor = Double.NaN;
  private String text;

  /**
   * Register a left click on an entity with the usual hit window.
   *
   * @param distance The distance in blocks along the ray of the crosshair.
   */
  public void attack(double distance) {
    attack(distance, CONFIRM_TICKS);
  }

  /**
   * Register a left click on an entity.
   *
   * @param confirmTicks The number of ticks after this one in which damage still counts for this click.
   */
  public void attack(double distance, int confirmTicks) {
    // the tick of the click itself is the first one the answer can show in
    pending = Math.max(0, confirmTicks) + 1;
    pendingReach = distance;
    idle = 0;
  }

  /**
   * Invoked once per tick.
   *
   * @param hurt Whether the player took damage this tick.
   * @param targetHurt Whether the entity attacked last took damage this tick.
   * @param comboIdleTicks The ticks without an attack after which the combo ends.
   */
  public void tick(boolean hurt, boolean targetHurt, int comboIdleTicks) {
    if (hurt) combo = 0;
    if (pending > 0) {
      pending--;
      if (targetHurt) {
        pending = 0;
        reach = pendingReach;
        combo++;
      }
    }
    if (idle < Integer.MAX_VALUE) idle++;
    if (idle > comboIdleTicks) combo = 0;
    if (idle > REACH_IDLE_TICKS) reach = 0;
  }

  /**
   * Returns the number of hits landed in a row.
   */
  public int combo() {
    return combo;
  }

  /**
   * Returns the distance of the last hit that landed, or 0 if there is none to show.
   */
  public double reach() {
    return reach;
  }

  /**
   * Returns {@link #reach} as the module shows it.
   *
   * <p>The text is only created when the reach changes.
   */
  public String reachText() {
    if (text == null || reach != textFor) {
      textFor = reach;
      text = blocks(reach);
    }
    return text;
  }

  public void clear() {
    combo = pending = 0;
    idle = 0;
    reach = pendingReach = 0;
  }

  /**
   * Returns a distance with at most two decimals and no trailing zeros, such as "2.87", "3" or "0".
   */
  public static String blocks(double distance) {
    synchronized (BLOCKS) {
      return BLOCKS.format(distance);
    }
  }

  /**
   * Returns what replaces the number in the combo text.
   *
   * <p>A combo of zero reads "No Combo" in the usual format. A format the player wrote always gets the number, including
   * zero.
   *
   * @return {@link #NO_COMBO}, or null if the number itself is shown.
   */
  public static String comboWord(int combo, String format) {
    return combo == 0 && usualFormat(format) ? NO_COMBO : null;
  }

  /**
   * Whether the format is the default one. An empty format also counts as it.
   */
  public static boolean usualFormat(String format) {
    return format == null || format.trim().isEmpty() || USUAL_FORMAT.equals(format);
  }
}
