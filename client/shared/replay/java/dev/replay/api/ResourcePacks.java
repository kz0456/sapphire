package dev.replay.api;

import java.util.List;

/**
 * The resource packs in the player's folders.
 *
 * <p>Clips store their names. See {@link Clip#packs}.
 */
public interface ResourcePacks {
  /**
   * Read the folders again.
   *
   * <p>This takes a moment, so it should only be done when a list opens.
   */
  void refresh();

  /**
   * Returns the names in the order of the game's own list. Packs inside a folder are named "folder/Pack.zip".
   */
  List<String> names();

  /**
   * Returns the current name of a clip's pack, which may have been moved to another folder. Null if it is gone.
   */
  String find(String name);

  /**
   * Returns the icon of a pack at this size. Never null.
   *
   * <p>Only a few new icons are loaded per frame.
   *
   * @param nameOrNull The name of the pack, or null for the game's own.
   */
  Thumbnail icon(String nameOrNull, int pixels);

  /**
   * Release the textures of all icons.
   */
  void release();
}
