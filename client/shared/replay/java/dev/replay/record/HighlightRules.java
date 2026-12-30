package dev.replay.record;

import dev.replay.api.HighlightKind;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Finds combos, kills and beds in what the server sends.
 *
 * <p>Uses no game classes, so scripts can check it.
 */
final class HighlightRules {
  /**
   * The values of an entity status packet.
   */
  private static final int HURT = 2, DEAD = 3;
  private static final int HIT_WAIT = 10, COMBO_BREAK = 60, KILL_WAIT = 100, BED_WAIT = 10, AGAIN = 40;

  /**
   * How many ticks a death without a message waits for the line that says what kind of kill it was.
   */
  private static final int LINE_WAIT = 4;
  private static final Pattern BED = Pattern.compile("\\bbed\\b"), COLOURS = Pattern.compile("§.");

  interface Found {
    void highlight(HighlightKind kind, int count);
  }

  interface Blocks {
    boolean gone(int x, int y, int z);
  }

  private final Found found;
  private final Blocks blocks;
  private final Map<Integer, Integer> attacked = new HashMap<>(), hit = new HashMap<>();
  private final Map<HighlightKind, Integer> last = new HashMap<>();
  private int combo, lastHit, silentKill = -1;

  private int[] bed;
  private String name = "";
  private Pattern by;

  HighlightRules(Found found, Blocks blocks) {
    this.found = found;
    this.blocks = blocks;
  }

  /**
   * Forget everything, as there is a new connection.
   */
  void clear() {
    attacked.clear();
    hit.clear();
    last.clear();
    combo = 0;
    silentKill = -1;
    bed = null;
  }

  void player(String now) {
    if (now.equals(name)) return;
    name = now;
    by = now.isEmpty() ? null : Pattern.compile("\\bby " + Pattern.quote(now) + "(?![\\w])", Pattern.CASE_INSENSITIVE);
  }

  /**
   * Invoked when the player hits another player.
   */
  void attack(int entity, int tick) {
    attacked.put(entity, tick);
    if (attacked.size() > 64) attacked.values().removeIf(at -> tick - at > HIT_WAIT);
  }

  void status(int entity, int status, boolean own, int comboHits, int tick) {
    if (status == HURT && own) combo = 0;
    if (own) return;
    if (status == HURT) {
      Integer at = attacked.remove(entity);
      if (at == null || tick - at > HIT_WAIT) return;
      if (hit.size() > 64) hit.values().removeIf(when -> tick - when > KILL_WAIT);
      hit.put(entity, tick);
      if (tick - lastHit > COMBO_BREAK) combo = 0;
      lastHit = tick;
      if (++combo % comboHits == 0) found(HighlightKind.COMBO, combo, tick);
    } else if (status == DEAD) {
      Integer at = hit.remove(entity);
      // the last hit arrives without a hurt status
      Integer struck = attacked.remove(entity);
      if (at != null && tick - at <= KILL_WAIT || struck != null && tick - struck <= HIT_WAIT) silentKill = tick;
    }
  }

  /**
   * Invoked when a line is added to the chat.
   */
  void chat(String text, int tick) {
    if (by == null) return;
    String line = COLOURS.matcher(text).replaceAll("").trim();
    if (line.indexOf(':') >= 0 || !by.matcher(line).find()) return;
    if (line.regionMatches(true, 0, name, 0, name.length())
        && (line.length() == name.length() || !Character.isLetterOrDigit(line.charAt(name.length())) && line.charAt(name.length()) != '_')) return;
    String lower = line.toLowerCase(Locale.ROOT);
    HighlightKind kind = BED.matcher(lower).find() ? HighlightKind.BED
        : lower.contains("final kill") ? HighlightKind.FINAL_KILL : HighlightKind.KILL;
    if (kind != HighlightKind.BED) silentKill = -1;
    found(kind, 1, tick);
  }

  /**
   * Invoked when the player breaks a bed, which the server may still undo.
   */
  void bed(int x, int y, int z, int tick) {
    bed = new int[] {x, y, z, tick};
  }

  void tick(int tick) {
    if (silentKill >= 0 && tick - silentKill >= LINE_WAIT) {
      silentKill = -1;
      found(HighlightKind.KILL, 1, tick);
    }
    if (bed != null && tick - bed[3] >= BED_WAIT) {
      int[] at = bed;
      bed = null;
      if (blocks.gone(at[0], at[1], at[2])) found(HighlightKind.BED, 1, tick);
    }
  }

  private void found(HighlightKind kind, int count, int tick) {
    HighlightKind family = kind == HighlightKind.FINAL_KILL ? HighlightKind.KILL : kind;
    Integer before = last.get(family);
    if (before != null && tick - before < AGAIN && kind != HighlightKind.COMBO) return;
    last.put(family, tick);
    found.highlight(kind, count);
  }
}
