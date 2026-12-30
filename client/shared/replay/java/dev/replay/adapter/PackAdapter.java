package dev.replay.adapter;

import java.util.List;
import net.minecraft.client.settings.GameSettings;

/**
 * The game's list of resource packs.
 *
 * <p>An entry is one pack in it, whose type differs between versions. Must be used from the client thread.
 */
public interface PackAdapter {
  List<?> entries();

  /**
   * Returns the packs which are in use, with the top one last.
   */
  List<?> chosen();

  /**
   * Change the list only.
   *
   * <p>The game loads the packs with {@code Minecraft.refreshResources}.
   */
  void choose(List<?> entries);
  String name(Object entry);

  /**
   * Release the file of a pack so the player can move or delete it. It opens again by itself.
   */
  void close(Object entry);

  /**
   * Returns the lists of names in the options, which are saved.
   */
  List<List<String>> saved(GameSettings options);
}
