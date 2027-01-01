package dev.sui.media;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Remembers the player that was last controlled, so that pausing it does not show another one that also plays.
 */
final class ShownPlayer {
  /**
   * The player whose track was read last.
   */
  String shown;
  private String held;

  /**
   * The players that played at the last read, or null right after one was controlled.
   */
  private Set<String> playing;

  boolean holds() { return held != null; }

  /**
   * Keep showing the current player.
   */
  void hold() {
    held = shown;
    playing = null;
  }

  /**
   * Returns the player to keep showing, or null to show what the system prefers.
   *
   * @param players Every player with a song, and whether it plays.
   */
  String pick(Map<String, Boolean> players) {
    if (held == null) return null;
    Set<String> now = new HashSet<>();
    boolean started = false;
    for (Map.Entry<String, Boolean> one : players.entrySet()) {
      if (!one.getValue()) continue;
      now.add(one.getKey());
      // somebody who starts another player wants to see that one
      if (playing != null && !playing.contains(one.getKey()) && !one.getKey().equals(held)) started = true;
    }
    playing = now;
    if (started || !players.containsKey(held)) held = null;
    return held;
  }
}
