package dev.sui.feature.saturation;

import dev.sapphire.text.T;
import dev.sui.feature.Features;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.hud.module.LabelModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shows more information on the hunger bar, in the spirit of AppleSkin.
 *
 * <p>A gold outline around the hunger icons shows saturation, an optional light bar behind them (off by default, as it
 * read as a stray backdrop) shows exhaustion, and holding food flashes what eating it would add. Drawing is done by
 * {@link SaturationHud}, called from the hunger bar mixin. "Show saturation value" adds a HUD box with the number,
 * which is moved and styled like any other HUD module.
 *
 * <p>This was written for Sapphire. AppleSkin itself is public domain.
 */
public final class SaturationModule extends LabelModule implements Features.Synced {
  static volatile SaturationModule instance;
  private static final String BAR = "Hunger bar", BOX = "Value box", UNIT = "Saturation", DEFAULT_FORMAT = "{value} {label}";

  final Setting.Toggle saturation = grouped(BAR, add(new Setting.Toggle(
      "Saturation outline", true, "A gold outline around the hunger icons for the saturation left before hunger drops")));
  final Setting.Toggle foodValues = grouped(BAR, add(new Setting.Toggle(
      "Food preview", true, "While holding food, the hunger and saturation eating it adds flash on the bar")));
  final Setting.Toggle healthRestored = grouped(BAR, add(new Setting.Toggle(
      "Healing preview", false, "While holding food, the health it can heal back over time flashes on the hearts")));
  final Setting.Toggle exhaustion = grouped(BAR, add(new Setting.Toggle(
      "Exhaustion bar", false, "A light bar behind the hunger icons: how close the next point is to being used up. Estimated, servers do not send it")));
  final Setting.Toggle showValue = grouped(BOX, add(new Setting.Toggle(
      "Show saturation value", false, "A box with the saturation left that you can move and style like other HUD modules")));
  private final Setting.Text format = grouped("Text", add(new Setting.Text("Format", DEFAULT_FORMAT,
      "How the text reads: {value} is the number, {label} is \"" + UNIT + "\". Just {value} shows only the number")));
  private final Setting.Toggle whole = grouped("Text", add(new Setting.Toggle("Whole number", false,
      "The value without its decimal, rounded up: it reads 0 only once saturation has run out")));
  private float shown = Float.NaN;
  private boolean builtWhole;
  private int builtLanguage = -1;

  /**
   * The format the label and the sample were built with.
   *
   * <p>Compared by reference, as it only changes when the player edits it.
   */
  private String builtFormat;

  public SaturationModule() {
    super(UNIT, true, Anchor.BOTTOM_CENTER, 51, -58, "20.0 " + UNIT);
    instance = this;
  }

  /**
   * The box only exists while the value is shown. Otherwise this is a plain feature card.
   */
  @Override public boolean hasHud() { return showValue.get(); }

  /**
   * The hunger bar comes first, then the box (its switch, its hold key and how its text reads), then the shared look.
   */
  @Override
  public List<Setting<?>> basicSettings() {
    List<Setting<?>> rest = super.basicSettings(), out = new ArrayList<>();
    out.add(saturation);
    out.add(foodValues);
    out.add(healthRestored);
    out.add(exhaustion);
    out.add(showValue);
    if (!hasHud()) return out;
    rest.removeAll(out);
    rest.remove(format);
    rest.remove(whole);
    for (Setting<?> s : new ArrayList<>(rest))
      if (s instanceof Setting.Key) {
        s.setGroup(BOX);
        out.add(s);
        rest.remove(s);
      }
    out.add(format);
    out.add(whole);
    out.addAll(rest);
    return out;
  }

  @Override
  public List<Setting<?>> advancedSettings() {
    List<Setting<?>> out = super.advancedSettings();
    if (!hasHud()) {
      out.remove(boxWidth);
      out.remove(boxHeight);
    }
    return out;
  }

  @Override
  public void tick() {
    if (mc.thePlayer == null) return;
    float value = mc.thePlayer.getFoodStats().getSaturationLevel();
    if (value == shown && format.get() == builtFormat && whole.get() == builtWhole && T.generation() == builtLanguage) return;
    shown = value;
    rebuild();
  }

  private void rebuild() {
    builtLanguage = T.generation();
    String f = format.get();
    builtFormat = f;
    builtWhole = whole.get();
    String pattern = T.t(f.trim().isEmpty() ? DEFAULT_FORMAT : f);
    // use the widest value (20), so the box does not move as the digits change.
    sample(fill(pattern, builtWhole ? "20" : "20.0"));
    if (!Float.isNaN(shown)) label(fill(pattern, value(shown)));
  }

  private String value(float v) {
    // round up, so 0 means none left. the small margin keeps 2.0000002 at 2.
    return builtWhole ? Integer.toString((int) Math.ceil(v - 0.001f)) : String.format(Locale.ROOT, "%.1f", v);
  }

  private static String fill(String pattern, String value) {
    return pattern.replace("{value}", T.number(value)).replace("{label}", T.t(UNIT));
  }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    // the format was edited in the menu (or loaded). rebuild once, before measuring.
    if (format.get() != builtFormat || whole.get() != builtWhole || T.generation() != builtLanguage) rebuild();
    super.draw(partialTicks, editor);
  }

  /**
   * Whether there is no hunger to show, as in creative and spectator.
   */
  @Override
  protected boolean nothingToShow() {
    return mc.thePlayer == null || mc.playerController == null || !mc.playerController.shouldDrawHUD();
  }

  /**
   * Keeps the exhaustion estimate up to date. Called every client tick.
   */
  @Override
  public void sync() {
    if (enabled()) SaturationHud.tick();
  }
}
