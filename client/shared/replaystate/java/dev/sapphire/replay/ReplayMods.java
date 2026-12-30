package dev.sapphire.replay;

import java.util.Collections;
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
  private static Set<String> hidden = Collections.emptySet();

  private ReplayMods() {}

  /**
   * Clear all known mods. Called when another replay opens.
   */
  public static void clear() {
    there.clear();
  }

  /**
   * Mark a mod as enabled in the replay.
   */
  public static void add(String name, boolean world) {
    there.put(name, world);
  }

  public static Map<String, Boolean> there() {
    return there;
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
