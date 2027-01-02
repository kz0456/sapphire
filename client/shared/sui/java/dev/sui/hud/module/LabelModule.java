package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;

/**
 * The base of modules with a single line of text.
 *
 * <p>The label is replaced on the tick. The box is at least as wide as the sample text, which stops it from trembling as
 * digits change, and is only resized when the width of the label changes. The strings and their widths are created when
 * the label or the look changes, never per frame.
 */
public abstract class LabelModule extends AbstractHudModule {
  static final String BRACKETS_OFF = "Off", BRACKETS_ALWAYS = "Always", BRACKETS_NO_BOX = "When background is off";

  /**
   * Whether the text is in square brackets, like [120 FPS].
   *
   * <p>"When background is off" draws plain text if the module has its box, and otherwise the text in brackets, sized to
   * the text. Text shadow follows its own setting in both cases. This is null on modules whose text the player writes
   * in full, such as Toggle sprint.
   */
  protected final Setting.Choice brackets;
  private String sample, label;

  /**
   * What is drawn for the sample and the label, including brackets if the look has them.
   */
  private String sampleShown, labelShown;
  private int sampleWidth = -1, labelWidth = -1;

  /**
   * The look the strings above were created for.
   */
  private boolean styled, bracketed, fitText, vanillaFont, boxed;

  /**
   * The number of resource reloads when the widths were measured, as a pack can change the widths of glyphs.
   */
  private int fontReloads = -1;

  /**
   * The language the strings were created in.
   */
  private int language = -1;

  /**
   * The padding and the smallest box the size was calculated for.
   */
  private float padUsed = -1, minWidthUsed = -1, minHeightUsed = -1;

  /**
   * The size of the smallest box while the background is on.
   *
   * <p>This makes every module with one line the same size no matter what it shows, which is 56 by 18 by default. Text
   * that needs more room still widens the box.
   */
  protected final Setting.Slider boxWidth, boxHeight;

  protected LabelModule(String name, boolean enabled, Anchor anchor, float x, float y, String sample, boolean bracketOption) {
    super(name, enabled, anchor, x, y, 48, 11);
    this.sample = sample;
    brackets = bracketOption
        ? grouped("Text", add(Setting.tip(new Setting.Choice("Brackets", BRACKETS_NO_BOX, BRACKETS_OFF, BRACKETS_ALWAYS, BRACKETS_NO_BOX),
            "Off: no brackets. Always: like [120 FPS]. When background is off: plain text in the box, [120 FPS] without it")))
        : null;
    boxWidth = grouped("Background", adv(new Setting.Slider("Box width", 56, 0, 200, 1, "The box is at least this wide")));
    boxHeight = grouped("Background", adv(new Setting.Slider("Box height", 18, 0, 60, 1, "The box is at least this high")));
  }

  protected LabelModule(String name, boolean enabled, Anchor anchor, float x, float y, String sample) {
    this(name, enabled, anchor, x, y, sample, true);
  }

  LabelModule(String name, Anchor anchor, float x, float y, String sample) {
    this(name, false, anchor, x, y, sample);
  }

  /**
   * Returns the text in brackets if the look has them.
   *
   * <p>Text that already starts with one is left alone.
   */
  private String wrap(String text) {
    text = T.t(text);
    if (text == null || !bracketed || text.startsWith("[")) return text;
    return "[" + text + "]";
  }

  protected final void label(String text) {
    if (text.equals(label) && labelWidth >= 0) return;
    label = text;
    labelWidth = -1;
    resize();
  }

  /**
   * Replace the sample, which is the text the box is at least as wide as and what the HUD editor shows.
   *
   * <p>It is measured on the next draw.
   */
  protected final void sample(String text) {
    if (text.equals(sample)) return;
    sample = text;
    sampleWidth = -1;
  }

  /**
   * Read the look, which is the brackets, background and font.
   *
   * @return Whether it changed since the strings were created, which then have to be measured again.
   */
  private boolean style() {
    String mode = brackets == null ? BRACKETS_OFF : brackets.get();
    boolean auto = BRACKETS_NO_BOX.equals(mode), box = background.get();
    boolean b = BRACKETS_ALWAYS.equals(mode) || auto && !box;
    boolean fit = auto && !box;
    boolean font = minecraftFont.get() || dev.sui.font.SapphireFontRenderer.minecraft;
    float pad = pad(), minWidth = boxWidth.get(), minHeight = boxHeight.get();
    int reloads = dev.sui.hud.FontReloads.count(), words = T.generation();
    if (styled && b == bracketed && fit == fitText && font == vanillaFont && box == boxed
        && pad == padUsed && minWidth == minWidthUsed && minHeight == minHeightUsed && reloads == fontReloads && words == language) return false;
    fontReloads = reloads;
    language = words;
    boxed = box;
    padUsed = pad;
    minWidthUsed = minWidth;
    minHeightUsed = minHeight;
    styled = true;
    bracketed = b;
    fitText = fit;
    vanillaFont = font;
    sampleWidth = labelWidth = -1;
    return true;
  }

  /**
   * Update the size of the box.
   *
   * <p>Also call this when a setting changes the width of the text.
   */
  protected final void resize() {
    style();
    if (sampleWidth < 0) {
      sampleShown = wrap(sample);
      sampleWidth = textWidth(sampleShown);
    }
    if (label == null) {
      labelShown = sampleShown;
      labelWidth = sampleWidth;
    } else if (labelWidth < 0) {
      labelShown = wrap(label);
      labelWidth = textWidth(labelShown);
    }
    // without a box the module is just the text. with one, the sample stops the box from trembling
    float w = fitText ? labelWidth : Math.max(labelWidth, sampleWidth), h = lineHeight();
    if (boxed) {
      w = Math.max(w, minWidthUsed - 2 * padUsed);
      h = Math.max(h, minHeightUsed - 2 * padUsed);
    } else if (!padded()) {
      // bare text keeps one row and one column clear, so the glyphs start at y 3 at a top anchor
      w += 2;
      h += 1;
    }
    size(w, h);
  }

  /**
   * Invoked when the look or font changed, to size the box again. Must be overridden by modules that do not size it for
   * the label.
   */
  protected void restyled() {
    resize();
  }

  /**
   * Returns the width.
   *
   * <p>If the look or font changed since the last draw, it is measured before the box is placed.
   */
  @Override
  public float width() {
    if (style()) restyled();
    return super.width();
  }

  @Override
  public float height() {
    if (style()) restyled();
    return super.height();
  }

  /**
   * Whether there is a background or border, and therefore a box for the padding to keep the text away from.
   */
  @Override
  protected boolean padded() {
    return background.get() || border.get();
  }

  /**
   * Returns the part of the text {@link #labelColor} applies to as {@code {start, end}} in the label or sample, or null
   * for all of it.
   *
   * <p>The rest is drawn in the text color.
   */
  protected int[] tintRange(boolean sampled) {
    return null;
  }

  /**
   * Returns the color of the text for this frame, which is the module's text color unless a subclass colors it by
   * value.
   */
  protected int labelColor() {
    return textColor.get();
  }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    if (style() || sampleWidth < 0 || labelWidth < 0) resize();
    // the editor shows the sample, unless the box is sized to the live text
    boolean sampled = editor && !fitText || label == null;
    String text = sampled ? sampleShown : labelShown;
    float x = (contentWidth() - (sampled ? sampleWidth : labelWidth)) / 2f + inkShift();
    // the glyphs are one row shorter than the line and sit in the middle of a taller box
    float y = Math.max(0, Math.round((contentHeight() - (lineHeight() - 1)) / 2f - 0.01f)) + inkShift();
    int color = labelColor();
    String raw = sampled ? sample : label;
    int[] tint = tintRange(sampled);
    if (tint == null || raw == null || tint[0] < 0 || tint[1] > raw.length() || tint[0] >= tint[1]) {
      text(text, x, y, color);
      return;
    }
    // brackets put one character in front of the text the range was measured in
    int shift = text.length() > raw.length() ? 1 : 0, from = tint[0] + shift, to = tint[1] + shift;
    String head = text.substring(0, from), mid = text.substring(from, to), tail = text.substring(to);
    text(head, x, y, textColor.get());
    x += textWidth(head);
    text(mid, x, y, color);
    text(tail, x + textWidth(mid), y, textColor.get());
  }
}
