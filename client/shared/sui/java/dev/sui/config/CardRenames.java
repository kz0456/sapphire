package dev.sui.config;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * Moves settings saved under the old names of cards to the new ones.
 *
 * <p>On 2026-11-22 four cards got plain names (Zoom, Time Changer, Hitboxes, Crosshair) and their keys were renamed with
 * them. The names are updated when the settings are read, so whether a card is on, its HUD place, its settings, its
 * hold key and its bound keys all carry over.
 *
 * <p>Does not depend on Minecraft, so the checks can run it.
 */
public final class CardRenames {
  /**
   * Pairs of old and new card names.
   */
  static final String[][] CARDS = {
    {"PolyZoom", "Zoom"},
    {"PolyTime", "Time Changer"},
    {"PolyHitbox", "Hitboxes"},
    {"PolyCrosshair", "Crosshair"},
    {"Sapphire Online", "Sapphire Online"}
  };

  /**
   * Pairs of old and new key descriptions, as written in options.txt ({@code key_<description>:<code>}).
   */
  static final String[][] KEYS = {
    {"PolyZoom: magnify", "Zoom: magnify"},
    {"PolyZoom: cinematic zoom", "Zoom: cinematic zoom"},
    {"PolyZoom: step closer", "Zoom: step closer"},
    {"PolyZoom: step back", "Zoom: step back"},
    {"PolyTime - push clock ahead", "Time Changer - push clock ahead"},
    {"PolyTime - pull clock back", "Time Changer - pull clock back"},
    {"Flip hitboxes (PolyHitbox)", "Flip hitboxes"}
  };

  private CardRenames() {}

  /**
   * Move each entry with an old name to its new name.
   *
   * @param byCard An object keyed by card name, such as "modules" in sui.json.
   */
  public static void moveCards(JsonObject byCard) {
    if (byCard == null) return;
    for (String[] rename : CARDS)
      if (byCard.has(rename[0]) && !byCard.has(rename[1])) byCard.add(rename[1], byCard.remove(rename[0]));
  }

  /**
   * Moves each old-named entry of a plain map keyed by card name (hold keys) to its new name.
   */
  public static <V> void moveCards(Map<String, V> byCard) {
    if (byCard == null) return;
    for (String[] rename : CARDS)
      if (byCard.containsKey(rename[0]) && !byCard.containsKey(rename[1])) byCard.put(rename[1], byCard.remove(rename[0]));
  }

  /**
   * Returns the description a key had before the rename, or null when it was not renamed.
   */
  public static String oldKey(String description) {
    for (String[] rename : KEYS) if (rename[1].equals(description)) return rename[0];
    return null;
  }

  /**
   * Returns the description a renamed key has now, or null when {@code description} is not an old one.
   */
  public static String newKey(String description) {
    for (String[] rename : KEYS) if (rename[0].equals(description)) return rename[1];
    return null;
  }

  /**
   * Returns the key code saved in options.txt for a key.
   *
   * <p>Falls back to the line of its old description. Returns null when neither is there, or when the line is damaged.
   */
  public static Integer savedKeyCode(List<String> optionsLines, String description) {
    Integer code = keyCode(optionsLines, description);
    String old = code == null ? oldKey(description) : null;
    return old == null ? code : keyCode(optionsLines, old);
  }

  private static Integer keyCode(List<String> lines, String description) {
    String prefix = "key_" + description + ":";
    Integer found = null;
    for (String line : lines) {
      if (!line.startsWith(prefix)) continue;
      try {
        found = Integer.valueOf(line.substring(prefix.length()).trim());
      } catch (NumberFormatException ignored) {
        // a damaged line counts as missing
      }
    }
    return found;
  }
}
