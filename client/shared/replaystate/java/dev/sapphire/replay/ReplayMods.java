package dev.sapphire.replay;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Holds the mods a replay shows, for the switches in Clips, and the ones the player has hidden.
 *
 * <p>Compiled into each mod that uses it, like {@code ReplayState}. Must be used from the client thread.
 */
public final class ReplayMods {
  /**
   * Everything the open replay has shown so far, by name. The value is true for mods drawn in the world and false for
   * boxes of the HUD.
   */
  private static final Map<String, Boolean> there = new TreeMap<>();

  /**
   * The boxes of the HUD that were not on the screen. The value is whether the replay can show them anyway.
   */
  private static final Map<String, Boolean> off = new TreeMap<>();

  /**
   * Where boxes are in the last picture as {x, y, width, height} in units of the HUD.
   */
  private static final Map<String, float[]> drawn = new HashMap<>();
  private static Set<String> hidden = Collections.emptySet(), added = Collections.emptySet();
  private static Map<String, float[]> spots = Collections.emptyMap();

  /**
   * Incremented when boxes were added or moved.
   */
  public static int revision;

  private ReplayMods() {}

  /**
   * Clear all known mods. Called when another replay opens.
   */
  public static void clear() {
    there.clear();
    off.clear();
    drawn.clear();
  }

  /**
   * Mark a mod as enabled in the replay.
   */
  public static void add(String name, boolean world) {
    there.put(name, world);
    off.remove(name);
  }

  /**
   * Mark a box as not on the screen.
   *
   * @param possible Whether the replay knows what it would show.
   */
  public static void off(String name, boolean possible) {
    if (!there.containsKey(name)) off.put(name, possible);
  }

  public static Map<String, Boolean> off() {
    return off;
  }

  public static Map<String, Boolean> there() {
    return there;
  }

  /**
   * Set the boxes to show although they were off, and where boxes are instead of their usual place. Called before each
   * picture.
   *
   * @param places The anchor, both offsets and the scale of each moved box.
   */
  public static void arrange(Set<String> more, Map<String, float[]> places) {
    if (more.equals(added) && places == spots) return;
    added = more;
    spots = places;
    revision++;
  }

  public static boolean added(String name) {
    return ReplayState.active && !added.isEmpty() && added.contains(name);
  }

  /**
   * Returns the place of a box which was moved in the open replay, or null.
   */
  public static float[] spot(String name) {
    return ReplayState.active && !spots.isEmpty() ? spots.get(name) : null;
  }

  public static void drawn(String name, float[] at) {
    drawn.put(name, at);
  }

  public static Map<String, float[]> drawn() {
    return drawn;
  }

  /**
   * Set the mods to leave out of the picture. Called before each picture.
   */
  public static void hide(Set<String> names) {
    hidden = names;
  }

  /**
   * Returns the hidden mods. The same set is returned as long as nothing changed.
   */
  public static Set<String> hidden() {
    return ReplayState.active ? hidden : Collections.<String>emptySet();
  }
}
