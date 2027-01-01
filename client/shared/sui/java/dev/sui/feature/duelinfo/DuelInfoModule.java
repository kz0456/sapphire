package dev.sui.feature.duelinfo;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.social.SafeText;
import java.util.Arrays;
import java.util.Locale;

/**
 * Shows counts from a one-on-one fight and the estimated health lead, while the fight lasts.
 *
 * <p>Counts are shown as yours, then your opponent's: hits, critical hits, hits taken while blocking, and healing potions
 * used and left. "(?)" marks the pots and health once the opponent was out of sight. The counting is done by
 * {@link DuelTracker}.
 */
public final class DuelInfoModule extends AbstractHudModule {
  public static volatile boolean on;
  private static final String UNSURE = " (?)", USUAL_FORMAT = "{label} {value}", LABEL = "{label}", VALUE = "{value}";
  private static final float GAP = 8;

  private final Setting.Toggle showName = grouped("Rows", add(new Setting.Toggle("Opponent", true, "Who you are fighting")));
  private final Setting.Toggle showHits = grouped("Rows", add(new Setting.Toggle("Hits", true, "Hits that landed: yours, then theirs")));
  private final Setting.Toggle showCrits = grouped("Rows", add(new Setting.Toggle("Crits", true, "Critical hits that landed: yours, then theirs")));
  private final Setting.Toggle showBlocked = grouped("Rows", add(new Setting.Toggle("Blocked hits", true,
      "Hits taken while blocking: yours, then theirs")));
  private final Setting.Toggle showPots = grouped("Rows", add(new Setting.Toggle("Pots", true,
      "Healing potions used: yours, then theirs. (?) once your opponent was out of sight")));
  private final Setting.Toggle showPotsLeft = grouped("Rows", add(new Setting.Toggle("Pots left", true,
      "Healing potions left: yours, then theirs (the kit's count less the ones they threw), and how many more you have."
          + " (?) once your opponent was out of sight")));
  private final Setting.Toggle showLead = grouped("Rows", add(new Setting.Toggle("Health lead", true,
      "Hearts you should be up (or down) by, worked out from the hits, potions and healing so far. (?) once your opponent was out of sight")));
  private final Setting.Text nameFormat = format("Opponent", showName), hitsFormat = format("Hits", showHits),
      critsFormat = format("Crits", showCrits), blockedFormat = format("Blocked hits", showBlocked), potsFormat = format("Pots", showPots),
      potsLeftFormat = format("Pots left", showPotsLeft), leadFormat = format("Health lead", showLead);
  private final Setting.Color labelColor = grouped("Color", add(new Setting.Color("Label color", 0xFFFFAA00, "Colour of the row names")));
  private final Setting.Color valueColor = grouped("Color", add(new Setting.Color("Value color", 0xFFFFFFFF, "Colour of the numbers")));
  private final Setting.Slider boxWidth = grouped("Background", adv(new Setting.Slider("Box width", 80, 20, 200, 1)));

  /**
   * The text of each row at the left and right edges, and where the value is in them.
   */
  private final Part[] left = parts(), right = parts();
  private final int[] colors = new int[7];
  private int rows;

  /**
   * The width of the box.
   *
   * <p>This only grows during a fight, so changing numbers never move it, and starts over with each fight.
   */
  private float widest, needed;
  private int widthKey = Integer.MIN_VALUE;

  /**
   * The indices of the numbers the rows are made of, in the order recordings keep them. Yours come first, then theirs.
   */
  private static final int HITS = 0, CRITS = 2, BLOCKED = 4, POTS = 6, LEFT = 8, LEAD = 10, FLAGS = 11, NUMBERS = 12;
  private static final int UNCERTAIN = 1, HAS_POTS = 2, HEALTH = 4;
  private final int[] numbers = new int[NUMBERS], told = new int[NUMBERS];
  private String name = "", toldName;
  private float toldWidth;

  private static final class Part {
    String text = "";
    int from, to;

    void fill(String pattern, String label, String value) {
      from = to = 0;
      StringBuilder out = new StringBuilder(32);
      for (int i = 0; i < pattern.length(); ) {
        if (pattern.startsWith(LABEL, i)) {
          out.append(label);
          i += LABEL.length();
        } else if (pattern.startsWith(VALUE, i)) {
          if (to == 0) from = out.length();
          out.append(value);
          if (to == 0) to = out.length();
          i += VALUE.length();
        } else {
          out.append(pattern.charAt(i++));
        }
      }
      text = out.toString();
    }
  }

  private static Part[] parts() {
    Part[] out = new Part[7];
    for (int i = 0; i < out.length; i++) out[i] = new Part();
    return out;
  }

  public DuelInfoModule() {
    super("Duel info", false, Anchor.TOP_RIGHT, 0, 14, 80, 40);
  }

  @Override protected boolean offInReplay() { return true; }
  @Override protected int recordedAs() { return HudValues.DUEL; }
  @Override protected boolean alwaysRecorded() { return true; }

  /**
   * Create the setting for how a row reads. The menu shows it by the name of the row, under the heading "Format".
   */
  private Setting.Text format(String row, Setting.Toggle shown) {
    Setting.Text format = grouped("Format", adv(new Setting.Text(row + " format", USUAL_FORMAT,
        "How the row reads: {label} is its name, {value} its numbers. Empty: {label} {value}")));
    format.label(() -> row);
    format.shownWhen(shown::get);
    return format;
  }

  /**
   * Records the numbers, the width the box has grown to and the name.
   */
  @Override protected void record(boolean shown) {
    if (!shown) {
      HudValues.show(HudValues.DUEL, null);
      return;
    }
    if (HudValues.shown(HudValues.DUEL) != null && name.equals(toldName) && widest == toldWidth && Arrays.equals(numbers, told)) return;
    System.arraycopy(numbers, 0, told, 0, NUMBERS);
    toldName = name;
    toldWidth = widest;
    StringBuilder out = new StringBuilder(64);
    for (int number : numbers) out.append(number).append(' ');
    HudValues.show(HudValues.DUEL, out.append(widest).append(' ').append(name).toString());
  }

  @Override protected void showRecorded(String value) {
    String[] parts = value.split(" ", NUMBERS + 2);
    for (int i = 0; i < NUMBERS; i++) numbers[i] = Integer.parseInt(parts[i]);
    name = SafeText.safeText(parts[NUMBERS + 1], 40);
    rows(false);
    // as wide as it was at that time, even right after a jump.
    size(Math.max(needed, Math.min(400, Float.parseFloat(parts[NUMBERS]))), linesHeight(rows));
  }

  @Override protected void replayJumped() {
    widthKey = Integer.MIN_VALUE;
    rows = 0;
  }

  @Override public void enabled(boolean value) {
    super.enabled(value);
    on = enabled();
  }

  @Override public void tick() {
    on = true;
    DuelTracker.INSTANCE.tick();
    build();
  }

  private void build() {
    DuelTracker t = DuelTracker.INSTANCE;
    // outside of a fight the rows are the editor's example.
    boolean sample = !t.active();
    if (!sample) {
      pair(HITS, t.you.hits, t.them.hits);
      pair(CRITS, t.you.crits, t.them.crits);
      pair(BLOCKED, t.you.blocked, t.them.blocked);
      pair(POTS, t.you.pots, t.them.pots);
      pair(LEFT, t.yourPotsLeft(), t.theirPotsLeft());
      numbers[LEAD] = Math.round(t.lead() * 2);
      numbers[FLAGS] = (t.uncertain() ? UNCERTAIN : 0) | (t.hasPots() ? HAS_POTS : 0) | (t.healthCounts() ? HEALTH : 0);
      name = t.opponentName();
    }
    rows(sample);
    int key = t.generation() * 31 + rows;
    if (key != widthKey) {
      widthKey = key;
      widest = 0;
    }
    widest = sample ? needed : Math.max(widest, needed);
    size(widest, linesHeight(rows));
  }

  private void pair(int at, int yours, int theirs) {
    numbers[at] = yours;
    numbers[at + 1] = theirs;
  }

  /**
   * Updates the rows as chosen by the player, and measures how wide they are.
   */
  private void rows(boolean sample) {
    int flags = numbers[FLAGS];
    String unsure = !sample && (flags & UNCERTAIN) != 0 ? UNSURE : "";
    int n = 0;
    if (showName.get()) n = row(n, nameFormat, "vs", sample ? T.t("Opponent") : name, valueColor.get());
    if (showHits.get()) n = row(n, hitsFormat, "Hits", sample ? "23 - 18" : pair(HITS), valueColor.get());
    if (showCrits.get()) n = row(n, critsFormat, "Crits", sample ? "6 - 4" : pair(CRITS), valueColor.get());
    if (showBlocked.get()) n = row(n, blockedFormat, "Blocked", sample ? "3 - 5" : pair(BLOCKED), valueColor.get());
    if (showPots.get()) n = row(n, potsFormat, "Pots", (sample ? "5 - 7" : pair(POTS)) + unsure, valueColor.get());
    // kits without healing potions have none left to show.
    if (showPotsLeft.get() && (sample || (flags & HAS_POTS) != 0)) {
      int mine = sample ? 25 : numbers[LEFT], theirs = sample ? 23 : numbers[LEFT + 1], lead = mine - theirs;
      n = row(n, potsLeftFormat, "Pots left", mine + " - " + theirs + " (" + (lead > 0 ? "+" : "") + lead + ")" + unsure, leadColor(lead));
    }
    // modes where hits do no damage (Boxing, Sumo) have no health lead.
    if (showLead.get() && (sample || (flags & HEALTH) != 0)) {
      float lead = sample ? 2.5f : numbers[LEAD] / 2f;
      int color = leadColor(lead);
      n = row(n, leadFormat, "Health", T.f("%s hearts", (lead > 0 ? "+" : "") + T.number(String.format(Locale.ROOT, "%.1f", lead))) + unsure, color);
    }
    rows = n;
    float w = 0;
    for (int i = 0; i < n; i++) w = Math.max(w, textWidth(left[i].text) + textWidth(right[i].text) + (left[i].text.isEmpty() || right[i].text.isEmpty() ? 0 : GAP));
    if (background.get() && n > 0) w = Math.max(w, boxWidth.get() - 2 * pad());
    needed = w;
  }

  private int leadColor(float lead) {
    return lead == 0 ? valueColor.get() : lead > 0 ? 0xFF55FF55 : 0xFFFF5555;
  }

  private String pair(int at) {
    return numbers[at] + " - " + numbers[at + 1];
  }

  /**
   * Adds a row.
   *
   * <p>Whatever belongs to the last of {label} and {value} is placed at the right edge, so the rows form columns
   * regardless of the format.
   */
  private int row(int n, Setting.Text format, String label, String value, int color) {
    String pattern = format.get().trim();
    if (pattern.isEmpty()) pattern = USUAL_FORMAT;
    label = T.t(label);
    int at = pattern.lastIndexOf(' ', Math.max(0, Math.max(pattern.lastIndexOf(LABEL), pattern.lastIndexOf(VALUE))));
    if (at < 0) at = pattern.contains(VALUE) && !pattern.contains(LABEL) ? 0 : pattern.length();
    left[n].fill(pattern.substring(0, at).trim(), label, value);
    right[n].fill(pattern.substring(at).trim(), label, value);
    colors[n] = color;
    return n + 1;
  }

  @Override protected boolean nothingToShow() {
    return rows == 0 || !fromRecording() && !DuelTracker.INSTANCE.active();
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    float y = 0, w = contentWidth();
    for (int i = 0; i < rows; i++, y += lineStep()) {
      part(left[i], 0, y, colors[i]);
      part(right[i], w - textWidth(right[i].text), y, colors[i]);
    }
  }

  private void part(Part part, float x, float y, int color) {
    String text = part.text;
    if (part.from > 0) text(text.substring(0, part.from), x, y, labelColor.get());
    if (part.to > part.from) text(text.substring(part.from, part.to), x + textWidth(text.substring(0, part.from)), y, color);
    if (part.to < text.length()) text(text.substring(part.to), x + textWidth(text.substring(0, part.to)), y, labelColor.get());
  }
}
