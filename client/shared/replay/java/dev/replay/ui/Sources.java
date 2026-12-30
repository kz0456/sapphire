package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.LibraryItem;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.SourceId;
import dev.replay.api.Thumbnail;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What is known about the files.
 *
 * <p>Asked for once, and only when it is shown.
 */
final class Sources {
  private static final Map<SourceId, SourceDetails> KNOWN = new HashMap<>();
  private static final Set<SourceId> ASKED = new HashSet<>();

  /**
   * Increased whenever more is known.
   */
  static int version;

  private Sources() {}

  /**
   * Returns the details of a file, or null until they are read or if they cannot be.
   */
  static SourceDetails details(SourceId id) {
    SourceDetails known = KNOWN.get(id);
    if (known != null || !ASKED.add(id)) return known;
    if (ASKED.size() > 2000) {
      ASKED.clear();
      KNOWN.clear();
    }
    Replays.engine().library().details(id).onEnd(job -> {
      if (job.result() == null) return;
      KNOWN.put(id, job.result());
      version++;
    });
    return null;
  }

  /**
   * Invoked when the files changed.
   *
   * <p>What failed before may work now.
   */
  static void changed() {
    ASKED.retainAll(KNOWN.keySet());
  }

  static void forget(SourceId id) {
    KNOWN.remove(id);
    ASKED.remove(id);
  }

  static LibraryItem item(SourceId id) {
    return Replays.engine().library().find(id);
  }

  /**
   * Returns the hits of the longest combo, or 0 while it is unknown.
   */
  static int hits(LibraryItem item) {
    if (!item.highlights.containsKey(dev.replay.api.HighlightKind.COMBO)) return 0;
    SourceDetails details = item.playable() ? details(item.id) : null;
    return details == null ? 0 : Words.hits(details.highlights);
  }

  static String title(LibraryItem item) {
    return item == null ? T.t("Missing file") : item.name.isEmpty() ? Words.title(item, hits(item)) : item.name;
  }

  /**
   * Returns the title as it is drawn.
   *
   * <p>A name the player typed is never translated.
   */
  static String shown(LibraryItem item) {
    return T.raw(title(item));
  }

  /**
   * Whether a moment can be shown.
   *
   * <p>It is asked for if not.
   */
  static boolean ready(SourceId id, int tick) {
    Thumbnail t = Replays.engine().thumbnails().get(id, tick);
    return t.ready && t.texture != 0;
  }

  /**
   * Draw the picture nearest to a moment.
   *
   * <p>It fills the box and is cut off at the sides where it does not fit.
   */
  static void picture(Ui ui, SourceId id, int tick, float x, float y, float w, float h, float r, int tint) {
    Thumbnail t = id == null ? Thumbnail.NOT_READY : Replays.engine().thumbnails().get(id, tick);
    if (!t.ready || t.texture == 0) {
      ui.fill(x, y, w, h, r, Look.alpha(0xFF0C0E12, (tint >>> 24) / 255F));
      if (w > 30 && h > 20) {
        float size = Math.min(16, h * 0.4F);
        ui.icon("film", x + (w - size) / 2, y + (h - size) / 2, size, Look.alpha(0xFF2B313C, (tint >>> 24) / 255F));
      }
      return;
    }
    float have = (float) t.width / t.height, want = w / h, cutU = 0, cutV = 0;
    if (have > want) cutU = (1 - want / have) / 2;
    else cutV = (1 - have / want) / 2;
    ui.image(t.texture, x, y, w, h, r, t.u * cutU, t.v * cutV, t.u * (1 - cutU), t.v * (1 - cutV), tint);
  }
}
