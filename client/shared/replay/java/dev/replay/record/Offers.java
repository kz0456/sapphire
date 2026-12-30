package dev.replay.record;

import dev.replay.api.ClipOffer;
import dev.replay.api.EngineSettings;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.OfferEnd;
import dev.replay.engine.EngineContext;
import java.util.ArrayList;
import java.util.List;

/**
 * Offers to keep what just happened as a clip.
 *
 * <p>Must be called on the client thread.
 */
final class Offers {
  private static final int LASTS = 200;

  interface Taker {
    void clip(int from, int to);
  }

  private final EngineContext context;
  private final Taker taker;
  private final List<Highlight> highlights = new ArrayList<>();
  private int id, from, to, until, now;

  Offers(EngineContext context, Taker taker) {
    this.context = context;
    this.taker = taker;
  }

  void highlight(Highlight highlight, int tick) {
    now = tick;
    EngineSettings s = context.settings();
    if (!s.instantReplay || highlight.kind == HighlightKind.MARKER || !s.offers.contains(highlight.kind)) return;
    int end = tick + s.highlightTailTicks, start = end - s.clipTicks;
    if (s.autoSaveHighlights) {
      taker.clip(start, end);
      return;
    }
    if (highlights.isEmpty()) {
      id++;
      from = start;
      to = end;
    }
    from = Math.min(from, start);
    to = Math.max(to, end);
    until = tick + LASTS;
    highlights.add(highlight);
    context.events().offer(open());
  }

  void tick(int tick) {
    now = tick;
    if (!highlights.isEmpty() && tick >= until) close(OfferEnd.TIMED_OUT);
  }

  ClipOffer open() {
    return highlights.isEmpty() ? null : new ClipOffer(id, new ArrayList<>(highlights), to - from, Math.max(0, until - now), LASTS);
  }

  void accept() {
    if (highlights.isEmpty()) return;
    taker.clip(from, to);
    close(OfferEnd.ACCEPTED);
  }

  void close(OfferEnd why) {
    ClipOffer offer = open();
    if (offer == null) return;
    highlights.clear();
    context.events().offerClosed(offer, why);
  }
}
