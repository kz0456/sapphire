package dev.sui.hud.module;

/**
 * The calculations and layout of the Ping module.
 *
 * <p>Uses no game types, so plain Java checks can run it.
 */
public final class PingMath {
  private PingMath() {}

  /**
   * Returns how many of the five signal bars are lit.
   *
   * <p>There are none before the first answer, and fewer as the ping rises.
   */
  public static int bars(int ping) {
    return ping < 0 ? 0 : ping < 150 ? 5 : ping < 300 ? 4 : ping < 600 ? 3 : ping < 1000 ? 2 : 1;
  }

  /**
   * Returns the change from one answer to the next in whole percent of the earlier one, or 0 if that was 0 or less.
   */
  public static int spike(int before, int now) {
    return before <= 0 ? 0 : (int) ((now - before) / (float) before * 100f);
  }

  /**
   * Returns the color step of a ping, which is 0 for low, 1 for medium, 2 for high or 3 for extreme.
   */
  public static int step(int ping, float low, float high, float extreme) {
    return ping < low ? 0 : ping < high ? 1 : ping < extreme ? 2 : 3;
  }

  /**
   * The mean of every {@code samples} answers in a row.
   *
   * <p>A new mean appears once a full batch is in, and then the batch starts over.
   */
  public static final class Average {
    private long sum;
    private int count, value = -1;

    public void add(int ping, int samples) {
      sum += ping;
      if (++count < Math.max(1, samples)) return;
      value = (int) (sum / count);
      sum = 0;
      count = 0;
    }

    /**
     * Returns the mean of the last full batch, or -1 before the first.
     */
    public int value() { return value; }

    public void clear() {
      sum = 0;
      count = 0;
      value = -1;
    }
  }

  /**
   * Decides when to measure, counted in client ticks.
   *
   * <p>This happens once a second. It measures on every second until there is an answer, and on every other second while
   * the answer is 0. Otherwise it waits for {@code interval} seconds and measures on the one after, so an interval of 5
   * measures every 6 seconds.
   */
  public static final class Schedule {
    private int ticks, counter;
    private boolean fresh = true;

    /**
     * Invoked once per client tick.
     *
     * @param latest The last answer, or -1 for none.
     * @return Whether a measurement is due on this tick.
     */
    public boolean tick(int latest, int intervalSeconds) {
      boolean second = ticks == 0;
      ticks = (ticks + 1) % 20;
      if (!second) return false;
      if (fresh || latest == -1 && counter == 0 || counter >= (latest == 0 ? 1 : Math.max(1, intervalSeconds))) {
        fresh = false;
        counter = 0;
        return true;
      }
      counter++;
      return false;
    }

    public void reset() {
      ticks = 0;
      counter = 0;
      fresh = true;
    }
  }

  /**
   * Everything measured for one server and one source, which is the schedule, the last answer, the average and the last
   * jump.
   *
   * <p>This only starts over when the server or the source changes.
   */
  public static final class Tracker {
    private final Schedule schedule = new Schedule();
    private final Average average = new Average();
    private String key;
    private int latest = -1, spike;
    private long spikeAt;
    private boolean spiked;

    /**
     * Switch to a server and source.
     *
     * @return Whether they changed, in which case the measurement starts over.
     */
    public boolean rekey(String next) {
      if (next == null ? key == null : next.equals(key)) return false;
      key = next;
      schedule.reset();
      average.clear();
      latest = -1;
      spiked = false;
      return true;
    }

    /**
     * Set a number known before the first answer, taken from the server list.
     *
     * <p>Values of 0 and below mean that it was not measured, and are ignored.
     */
    public void seed(int ping) {
      if (latest < 0 && ping > 0) latest = ping;
    }

    /**
     * Invoked once per client tick.
     *
     * @return Whether a measurement is due on this tick.
     */
    public boolean tick(int intervalSeconds) {
      return schedule.tick(latest, intervalSeconds);
    }

    /**
     * Add an answer, which updates the latest number and the average, and counts as a jump if it moved enough.
     *
     * <p>The last number is kept if {@code ping} is below 0.
     */
    public void answer(int ping, long nowMillis, int samples, float mediumPercent) {
      if (ping < 0) return;
      int before = latest;
      latest = ping;
      average.add(ping, samples);
      if (before < 0) return;
      int change = PingMath.spike(before, ping);
      if (Math.abs(change) >= mediumPercent) {
        spike = change;
        spikeAt = nowMillis;
        spiked = true;
      }
    }

    public int latest() { return latest; }

    /**
     * Returns the number to show, or -1 for none.
     *
     * <p>This is the average if it is wanted and a full batch is in, and the latest number otherwise.
     */
    public int shown(boolean averaged) {
      return averaged && average.value() >= 0 ? average.value() : latest;
    }

    /**
     * Whether a jump is shown, which is the case for five seconds.
     */
    public boolean spiked(long nowMillis) {
      if (spiked && nowMillis - spikeAt >= 5000L) spiked = false;
      return spiked;
    }

    /**
     * Returns the last jump in percent.
     */
    public int spike() { return spike; }
  }

  /**
   * Where things are placed inside the content area.
   *
   * <p>The box adds the padding on every side.
   */
  public static final class Layout {
    public float width, height, textX, textY, iconCenter, iconBottom;
  }

  /**
   * Create the layout.
   *
   * <p>The module is a block with a height of 10 as bare text, 18 with its box and 28 with the signal bars, for a line of
   * text that is 9 high. The text is 1, 5 or 18 below the top of the block, and the bars stand on row 14. A taller box
   * keeps the block in its middle. Bare text starts at the left edge and is centered in a box.
   *
   * @param pad The padding of the box, or 0 for bare text.
   * @param minWidth The smallest width of the box.
   * @param minHeight The smallest height of the box.
   */
  public static Layout layout(boolean boxed, boolean icon, boolean brackets, float pad, float textWidth,
      float minWidth, float minHeight, int lineHeight) {
    Layout out = new Layout();
    int glyph = lineHeight - 1;
    float block = glyph + (icon ? 20 : boxed ? 10 : 2);
    float box = boxed ? Math.max(block, minHeight + (icon ? 10 : 0)) : block;
    out.height = Math.max(box - 2 * pad, icon ? glyph + 12 : lineHeight);
    float top = (out.height + 2 * pad - block) / 2f - pad;
    out.textY = Math.round(top + (icon ? 18 : boxed ? 5 : 1));
    out.iconBottom = Math.round(top + 14);
    float lead = !boxed && icon ? 4 : 0, trail = boxed ? 0 : (brackets ? 4 : 1) + (icon ? 4 : 0);
    out.width = Math.max(lead + textWidth + trail, boxed ? minWidth - 2 * pad : 0);
    out.textX = boxed ? (out.width - textWidth) / 2f : lead;
    out.iconCenter = out.width / 2f;
    return out;
  }
}