package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.ClipOffer;
import dev.replay.api.RecorderStatus;
import dev.replay.api.Replays;
import dev.replay.ui.kit.Look;
import dev.sui.feature.clips.ClipsModule;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.gui.UiClock;
import dev.sui.sapphire.Soft;

/**
 * The status box on the HUD, with the dot and time of the recording and short messages that stretch out of it.
 *
 * <p>It never covers more than one line.
 */
final class Pill {
  private static final float GROW = 0.19F, SHRINK = 0.18F;

  /**
   * What the box shows.
   *
   * <p>Two with the same key are the same thing with another number.
   */
  private static final class Content {
    final String key, text;
    final int dot;
    final boolean paused, clock;

    Content(String key, int dot, boolean paused, String text, boolean clock) {
      this.key = key;
      this.dot = dot;
      this.paused = paused;
      this.text = text;
      this.clock = clock;
    }
  }

  private Content shown, before, message, wanted;
  private long messageEnds, changedAt, frameAt;
  private float width, opacity;
  private RecorderStatus status = RecorderStatus.off();
  private int offerId = -1, offerSize;
  private long offerEnds;

  private static float seconds(long from, long now) {
    return (now - from) / 1.0e9F;
  }

  void say(String text, int dot, float seconds) {
    text = T.t(text);
    message = new Content(text, dot, false, text, false);
    messageEnds = UiClock.nanos() + (long) (seconds * 1.0e9);
  }

  /**
   * Show a message until something else is shown, or for a limited time at most.
   */
  void working(String text) {
    say(text, 0, 20);
  }

  void quiet() {
    messageEnds = 0;
  }

  /**
   * Returns the offer that is shown, or null.
   */
  ClipOffer offer() {
    ClipOffer offer = Replays.engine().highlights().offer();
    if (offer == null) {
      offerId = -1;
      return null;
    }
    long now = UiClock.nanos();
    if (offer.id != offerId || offer.highlights.size() != offerSize) {
      offerId = offer.id;
      offerSize = offer.highlights.size();
      offerEnds = now + 6_000_000_000L;
    }
    return now < offerEnds ? offer : null;
  }

  /**
   * Invoked every tick to decide what to show.
   */
  void tick(ClipsModule module) {
    boolean on = module.enabled();
    long now = UiClock.nanos();
    status = on ? Replays.engine().recording().status() : RecorderStatus.off();
    if (message != null && now > messageEnds) message = null;
    if (Replays.engine().player().session() != null) {
      wanted = null;
      return;
    }
    ClipOffer offer = on ? offer() : null;
    if (on && offer == null && Replays.engine().highlights().offer() != null) Replays.engine().highlights().decline();
    if (message != null) wanted = message;
    else if (offer != null) {
      String key = UiPart.keyName(module.clipKey.code());
      wanted = new Content("offer " + offer.id + " " + offer.highlights.size(), Words.color(offer.highlights.get(offer.highlights.size() - 1).kind), false,
          Words.highlights(offer.highlights) + (key.isEmpty() ? "" : " \u00B7 " + T.f("%s to save", key)), false);
    } else wanted = state(module);
  }

  private Content state(ClipsModule module) {
    boolean paused = status.state == RecorderStatus.State.PAUSED;
    if (status.problem != null && status.state != RecorderStatus.State.OFF) {
      String words = Words.brief(status.problem);
      return new Content("problem", Look.WARN, false, Character.toUpperCase(words.charAt(0)) + words.substring(1), false);
    }
    if (status.state == RecorderStatus.State.ERROR) return new Content("problem", Look.WARN, false, T.t("Not recording"), false);
    if (status.state != RecorderStatus.State.RECORDING && !paused) return null;
    return new Content("record", module.showDot.get() ? module.dotColor.get() : 0, paused,
        module.showText.get() ? Words.length(status.recordedTicks) : "", true);
  }

  private static Content sample(ClipsModule module) {
    return new Content("sample", module.showDot.get() ? module.dotColor.get() : 0, false, module.showText.get() ? "0:42" : "", true);
  }

  /**
   * Whether the box is shown.
   *
   * <p>It never is during a replay, as it would be in the video.
   */
  boolean shown() {
    return Replays.engine().player().session() == null && (wanted != null || shown != null || message != null);
  }

  private float dotWidth(ClipsModule module, Content c) {
    if (c.dot == 0) return 0;
    return module.dotSize.get() + (c.text.isEmpty() ? 0 : module.gap.get());
  }

  private float width(ClipsModule module, Content c) {
    return Math.max(module.rowHeight() * 0.6F, dotWidth(module, c) + (c.clock ? digits(module, c.text, 0, 0) : module.widthOf(c.text)));
  }

  /**
   * Invoked once per frame to move from what was shown to what is wanted.
   */
  private void move(ClipsModule module) {
    long now = UiClock.nanos();
    if (now == frameAt) return;
    float dt = frameAt == 0 ? 0 : Math.min(0.1F, seconds(frameAt, now));
    frameAt = now;
    boolean other = wanted == null != (shown == null) || wanted != null && !wanted.key.equals(shown.key);
    if (other && wanted != null) {
      before = shown;
      changedAt = now;
      if (shown == null) {
        width = module.rowHeight() * 0.6F;
        opacity = 0;
      }
    }
    if (wanted != null) shown = wanted;
    boolean leaving = wanted == null;
    float target = leaving ? module.rowHeight() * 0.6F : width(module, shown);
    width = glide(width, target, target > width ? GROW : SHRINK, dt);
    opacity = glide(opacity, leaving ? 0 : 1, leaving ? SHRINK : GROW, dt);
    if (leaving && opacity < 0.01F) shown = before = null;
  }

  private static float glide(float value, float target, float seconds, float dt) {
    float gap = target - value;
    return Math.abs(gap) < 0.01F ? target : value + gap * (1 - (float) Math.exp(-dt * 4.6F / seconds));
  }

  float width(ClipsModule module, boolean sample) {
    if (sample) return width(module, sample(module));
    move(module);
    return shown == null ? 0 : width;
  }

  float opacity(boolean sample) {
    return sample ? 1 : opacity;
  }

  void draw(ClipsModule module, boolean sample) {
    if (sample) {
      content(module, sample(module), 1, Float.MAX_VALUE);
      return;
    }
    if (shown == null) return;
    float in = Look.settle(seconds(changedAt, frameAt) / GROW);
    if (before != null && in < 1) content(module, before, opacity * Math.max(0, 1 - in * 2.5F), width);
    else before = null;
    content(module, shown, opacity * in, width);
  }

  /**
   * Draw the content.
   *
   * <p>Text that does not fit yet fades out at the edge of the box.
   */
  private void content(ClipsModule module, Content c, float alpha, float room) {
    if (alpha < 0.03F) return;
    float dot = module.dotSize.get(), middle = module.rowHeight() / 2, px = 1F / SapphireFontRenderer.hudPixels;
    if (c.dot != 0) {
      float light = 1;
      if (c.clock && module.blink.get() && !c.paused) light = 0.55F + 0.45F * (float) Math.cos(UiClock.nanos() / 1.0e9 * Math.PI);
      int color = Look.alpha(c.dot, alpha * light);
      if (c.paused) {
        float bar = Math.max(1, dot * 0.3F);
        Soft.rounded(0, middle - dot / 2, bar, dot, bar / 2, Look.alpha(c.dot, alpha * 0.75F), px);
        Soft.rounded(dot - bar, middle - dot / 2, bar, dot, bar / 2, Look.alpha(c.dot, alpha * 0.75F), px);
      } else Soft.rounded(0, middle - dot / 2, dot, dot, dot / 2, color, px);
    }
    float x = dotWidth(module, c);
    int color = Look.alpha(module.color(), alpha * (c.paused ? 0.65F : 1));
    if (c.clock) digits(module, c.text, x, color);
    else if (x + module.widthOf(c.text) <= room + 0.5F) module.write(c.text, x, color);
    else letters(module, c.text, x, room, color);
  }

  private static void letters(ClipsModule module, String text, float x, float room, int color) {
    for (int i = 0; i < text.length(); i++) {
      String letter = text.substring(i, i + 1);
      float end = x + module.widthOf(letter), left = room - end;
      if (left <= 0) return;
      module.write(letter, x, Look.alpha(color, Math.min(1, left / 10)));
      x = end;
    }
  }

  /**
   * Draw a time with every digit in a cell of its own, which stops it from trembling.
   *
   * @return The width.
   */
  private static float digits(ClipsModule module, String text, float x, int color) {
    float cell = module.widthOf("0"), at = x;
    for (int i = 0; i < text.length(); i++) {
      String letter = text.substring(i, i + 1);
      float own = module.widthOf(letter), step = Character.isDigit(text.charAt(i)) ? Math.max(cell, own) : own;
      if (color != 0) module.write(letter, at + (step - own) / 2, color);
      at += step;
    }
    return at - x;
  }

}
