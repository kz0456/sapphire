package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;

/**
 * A label that shows one number, such as FPS, CPS or ping.
 *
 * <p>The module passes the number and its name separately, and the player's format puts them together with {value} and
 * {label}. The number can also hide the module or choose the color of the text. The text is only created again when the
 * number, its text or the format changes.
 */
abstract class ValueModule extends LabelModule {
  static final String HIDE_OFF = "Off", HIDE_AT = "At", HIDE_ABOVE = "Above", HIDE_BELOW = "Below";
  static final int RED = 0xFFFF5555, GREEN = 0xFF55FF55, ORANGE = 0xFFFFAA00;
  private static final String DEFAULT_FORMAT = "{value} {label}";

  /**
   * The difference below which numbers count as equal.
   *
   * <p>Values of sliders are floats, and the numbers shown have at most one decimal.
   */
  private static final double EPS = 1e-3;

  /**
   * The range of the slider for the number, and the defaults of the color rule.
   */
  static final class Range {
    final float max, step, below, atOrAbove;
    final int belowColor, aboveColor;

    Range(float max, float step, float below, int belowColor, float atOrAbove, int aboveColor) {
      this.max = max;
      this.step = step;
      this.below = below;
      this.belowColor = belowColor;
      this.atOrAbove = atOrAbove;
      this.aboveColor = aboveColor;
    }
  }

  private final String unit, sampleValue;
  private final Setting.Text format;
  private final Setting.Choice hideWhen;
  private final Setting.Slider hideValue;
  private final Setting.Toggle colorByValue;
  private final Setting.Slider below, atOrAbove;
  private final Setting.Color belowColor, aboveColor;

  /**
   * The number the rules use and its text for {value}. NaN if there is none, such as the ping in singleplayer.
   */
  protected double number = Double.NaN;
  private String valueText;
  private int lastInt = Integer.MIN_VALUE;

  /**
   * The formats the label and the sample were created with.
   *
   * <p>These are compared by reference, as a format only changes when the player edits it.
   */
  private String builtFormat, sampleFormat;

  /**
   * The languages the label and the sample were created in.
   */
  private int builtLanguage = -1, sampleLanguage = -1;

  /**
   * Where the number is in the text last created by {@link #fill}, in the label and in the sample.
   */
  private int filledFrom = -1, filledTo = -1;
  private final int[] labelRange = new int[2], sampleRange = new int[2];

  /**
   * Create a module.
   *
   * @param unit The name of the number for {label}, such as "FPS".
   * @param sampleValue A typical number, which makes the box wide enough before the first tick and in the HUD editor.
   */
  ValueModule(String name, boolean enabled, Anchor anchor, float x, float y, String unit, String sampleValue, Range range) {
    this(name, enabled, anchor, x, y, unit, sampleValue, range, true);
  }

  /**
   * Create a module.
   *
   * @param colorRule False for a module that colors its number by a rule of its own, such as the ping.
   */
  ValueModule(String name, boolean enabled, Anchor anchor, float x, float y, String unit, String sampleValue, Range range, boolean colorRule) {
    super(name, enabled, anchor, x, y, sampleValue + " " + unit);
    this.unit = unit;
    this.sampleValue = sampleValue;
    format = grouped("Text", adv(new Setting.Text("Format", DEFAULT_FORMAT,
        "How the text reads: {value} is the number, {label} is \"" + unit + "\". Empty: " + DEFAULT_FORMAT)));
    hideWhen = grouped("Hide", adv(Setting.tip(new Setting.Choice("Hide when", HIDE_OFF, HIDE_OFF, HIDE_AT, HIDE_ABOVE, HIDE_BELOW),
        "Hide the module when the number is at, above or below Hide value")));
    hideValue = grouped("Hide", adv(new Setting.Slider("Hide value", 0, 0, range.max, range.step, "The number Hide when compares with")));
    if (!colorRule) {
      colorByValue = null;
      below = atOrAbove = null;
      belowColor = aboveColor = null;
      return;
    }
    colorByValue = grouped("Color by value", adv(new Setting.Toggle("Color by value", false,
        "Colour the text by the number: one colour below a value, another at or above a second value")));
    below = grouped("Color by value", adv(new Setting.Slider("Below", range.below, 0, range.max, range.step,
        "Numbers under this use Below color")));
    belowColor = grouped("Color by value", adv(new Setting.Color("Below color", range.belowColor, "Text colour for numbers under Below")));
    atOrAbove = grouped("Color by value", adv(new Setting.Slider("At or above", range.atOrAbove, 0, range.max, range.step,
        "Numbers from this up use At or above color")));
    aboveColor = grouped("Color by value", adv(new Setting.Color("At or above color", range.aboveColor,
        "Text colour for numbers at or above At or above")));
  }

  /**
   * Use {@code pattern} as the default format of this module.
   */
  protected final void defaultFormat(String pattern) {
    format.makeDefault(pattern);
  }

  /**
   * Show a whole number.
   *
   * <p>This is cheap to call every tick, as nothing is created unless the number or the format changed.
   */
  protected final void value(int n) {
    if (n == lastInt && valueText != null && current()) return;
    lastInt = n;
    number = n;
    valueText = Integer.toString(n);
    rebuild();
  }

  /**
   * Show {@code text} for {value}.
   *
   * @param n The number the hide and color rules use, or NaN for none.
   */
  protected final void value(double n, String text) {
    number = n;
    lastInt = Integer.MIN_VALUE;
    if (text.equals(valueText) && current()) return;
    valueText = text;
    rebuild();
  }

  /**
   * Record the number as it is shown, for modules that show a whole one.
   */
  protected final void recordWhole(boolean shown) {
    if (shown && !Double.isNaN(number)) dev.sapphire.replay.HudValues.show(recordedAs(), (int) number);
    else dev.sapphire.replay.HudValues.show(recordedAs(), null);
  }

  /**
   * Show that there is no number, with {@code text} such as "--".
   *
   * <p>The hide and color rules do not apply.
   */
  protected final void noValue(String text) {
    value(Double.NaN, text);
  }

  private boolean current() {
    return format.get() == builtFormat && T.generation() == builtLanguage;
  }

  private void rebuild() {
    String f = format.get();
    builtFormat = f;
    builtLanguage = T.generation();
    // a format the player wrote is not in the word lists and stays as it is
    String pattern = T.t(f.trim().isEmpty() ? DEFAULT_FORMAT : f);
    if (f != sampleFormat || builtLanguage != sampleLanguage) {
      sampleFormat = f;
      sampleLanguage = builtLanguage;
      sample(fill(pattern, sampleValue));
      sampleRange[0] = filledFrom;
      sampleRange[1] = filledTo;
    }
    if (valueText != null) {
      label(fill(pattern, valueText));
      labelRange[0] = filledFrom;
      labelRange[1] = filledTo;
    }
  }

  /**
   * Whether only the number and the unit right after it use the value color. The rest uses the text color.
   */
  protected boolean tintValueOnly() {
    return false;
  }

  @Override
  protected int[] tintRange(boolean sampled) {
    return tintValueOnly() ? sampled ? sampleRange : labelRange : null;
  }

  private String fill(String pattern, String number) {
    String value = T.number(T.in("value", number)), unit = T.t(this.unit);
    StringBuilder out = new StringBuilder(pattern.length() + 16);
    filledFrom = filledTo = -1;
    for (int i = 0; i < pattern.length(); ) {
      if (pattern.startsWith("{value}", i)) {
        if (filledFrom < 0) filledFrom = out.length();
        out.append(value);
        filledTo = out.length();
        i += 7;
        // the unit belongs to the number in "{value} {label}"
        if (pattern.startsWith(" {label}", i)) {
          out.append(' ').append(unit);
          filledTo = out.length();
          i += 8;
        }
      } else if (pattern.startsWith("{label}", i)) {
        out.append(unit);
        i += 7;
      } else {
        out.append(pattern.charAt(i++));
      }
    }
    return out.toString();
  }

  @Override
  protected boolean nothingToShow() {
    String when = hideWhen.get();
    if (HIDE_OFF.equals(when) || Double.isNaN(number)) return false;
    double x = hideValue.get();
    if (HIDE_AT.equals(when)) return Math.abs(number - x) < EPS;
    if (HIDE_ABOVE.equals(when)) return number > x + EPS;
    return HIDE_BELOW.equals(when) && number < x - EPS;
  }

  @Override
  protected int labelColor() {
    if (colorByValue == null || !colorByValue.get() || Double.isNaN(number)) return textColor.get();
    if (number < below.get() - EPS) return belowColor.get();
    if (number >= atOrAbove.get() - EPS) return aboveColor.get();
    return textColor.get();
  }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    // the format was edited in the menu (or loaded). rebuild once, before measuring.
    if (!current()) rebuild();
    super.draw(partialTicks, editor);
  }
}
