package dev.sapphire.replay;

import java.util.Arrays;

/**
 * Holds what the HUD shows and a replay cannot work out again, such as the frame rate, the ping and the song.
 *
 * <p>While recording, the modules put their values in here and the recorder writes down what changed. A replay puts the
 * values back for the same modules. Values are short texts whose format only the module knows.
 *
 * <p>Compiled into each mod that uses it, like {@code ReplayState}. Must be used from the client thread.
 */
public final class HudValues {
  /**
   * Ids of the values. These are stored in recordings, so a number must never be given another meaning.
   */
  public static final int FPS = 0, PING = 1, REACH = 2, COMBO = 3, SPRINT = 4, CLICKS = 5, DUEL = 6, SONG = 7, COVER = 8,
      PEARL = 9, COOLDOWNS = 10, HELD = 11, SKY = 12,
      // what a server shows through Apollo, set by dev.envoy.ReplayScene.
      WAYPOINTS = 13, TEAM = 14, PARTY = 15, BEAMS = 16, BORDERS = 17, HOLOGRAMS = 18, NAMETAGS = 19, FIRE = 20, TNT = 21,
      SERVER_COOLDOWNS = 22,
      // who wears a Sapphire badge or cape.
      BADGES = 23,
      // which boxes of the HUD are on, set by AbstractHudModule.
      MODS = 24,
      // whether chat is visible (1) or hidden by the player (0), set by ChatModule.
      CHAT = 25;
  public static final int COUNT = 26;

  /**
   * The maximum length of a value. Longer ones are neither recorded nor read.
   */
  private static final int LONGEST = 1024, LONGEST_COVER = 16_384;

  /**
   * The maximum length of a list of things in the world. In UTF-8 it still has to fit into a recording's longest text.
   */
  public static final int LONGEST_LIST = 10_000;

  /**
   * Whether a recorder is currently interested in the values.
   *
   * <p>Written by the recorder, and also read by the media thread.
   */
  public static volatile boolean recording;

  /**
   * How many ticks ago a key press happened which the replay is repeating after a jump.
   */
  public static int pressAge;

  /**
   * Incremented with every value a replay puts back.
   */
  public static int revision;

  private static final String[] live = new String[COUNT], replayed = new String[COUNT];

  /**
   * The numeric form of each value in {@link #live}.
   */
  private static final int[] numbers = new int[COUNT];

  /**
   * The replay tick each value was recorded at.
   */
  private static final int[] since = new int[COUNT];
  private static int replayTick;
  private static double partial;

  private HudValues() {}

  /**
   * Set what is currently on the screen. Does nothing if the value did not change.
   *
   * @param value The new value, or null if nothing is shown.
   */
  public static void show(int id, String value) {
    if (value != null && !fits(id, value)) value = null;
    if (value == null ? live[id] == null : value.equals(live[id])) return;
    live[id] = value;
    numbers[id] = Integer.MIN_VALUE;
  }

  /**
   * Set a whole number that is currently on the screen. No text is created while the number stays the same.
   */
  public static void show(int id, int value) {
    if (live[id] != null && numbers[id] == value) return;
    numbers[id] = value;
    live[id] = Integer.toString(value);
  }

  /**
   * Set a value which runs on by itself and begins now. Its age starts over even if the text is the same as before.
   */
  public static void begin(int id, String value) {
    show(id, null);
    show(id, new String(value));
  }

  /**
   * Returns the current text. The same object is returned as long as nothing changed.
   */
  public static String shown(int id) {
    return live[id];
  }

  /**
   * Invoked when a recorder starts or stops.
   */
  public static void recording(boolean on) {
    if (recording == on) return;
    recording = on;
    Arrays.fill(live, null);
  }

  /**
   * Returns what was on the screen at the moment the replay shows, or null if there was nothing or it was not recorded.
   */
  public static String replayed(int id) {
    return ReplayState.active ? replayed[id] : null;
  }

  /**
   * Returns how many ticks ago the current value was recorded. Useful for values which run on by themselves.
   */
  public static int age(int id) {
    return replayTick - since[id];
  }

  /**
   * The same as {@link #age}, including the fraction of the current tick.
   */
  public static double exactAge(int id) {
    return replayTick - since[id] + partial;
  }

  /**
   * Returns the time a value was recorded at, on the clock of {@link #gameMillis}.
   */
  public static long startMillis(int id) {
    return since[id] * 50L;
  }

  /**
   * Returns the time to use for anything timed by a server. This is the clock of the game, or one counting ticks in a
   * replay.
   *
   * <p>Must be called on the client thread.
   */
  public static long gameMillis() {
    return ReplayState.active ? (long) ((replayTick + partial) * 50) : System.currentTimeMillis();
  }

  public static long gameNanos() {
    return ReplayState.active ? (long) ((replayTick + partial) * 50_000_000) : System.nanoTime();
  }

  /**
   * Put back a recorded value. Numbers and lengths come from a file, so they are checked.
   */
  public static void replay(int id, String value, int age) {
    // written by a newer version.
    if (id < 0 || id >= COUNT) return;
    replayed[id] = value != null && fits(id, value) ? value : null;
    since[id] = replayTick - Math.max(0, age);
    revision++;
  }

  /**
   * Invoked when the next tick of the replay begins.
   */
  public static void replayTick() {
    replayTick++;
    partial = 0;
  }

  /**
   * Set how far the current picture is on the way to the next tick.
   */
  public static void partial(double part) {
    partial = part;
  }

  /**
   * Clear all replayed values. Called before a jump puts back other values, and when the replay ends.
   */
  public static void clearReplay() {
    Arrays.fill(replayed, null);
    revision++;
  }

  private static boolean fits(int id, String value) {
    return value.length() <= (id == COVER ? LONGEST_COVER : id >= WAYPOINTS ? LONGEST_LIST : LONGEST);
  }
}
