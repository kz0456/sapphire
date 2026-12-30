package dev.replay.play;

import dev.replay.adapter.ViewSample;
import dev.replay.adapter.WorldAdapter;
import dev.replay.api.CameraPose;
import net.minecraft.util.Timer;

/**
 * What the player session needs from the game besides the shared {@link WorldAdapter}.
 */
public interface Game extends WorldAdapter, Walls {
  /**
   * Set where to report what had to be skipped.
   */
  void problems(Problems list);

  /**
   * Replace the timer and return the old one.
   */
  Timer timer(Timer next);

  /**
   * Returns the chat, HUD and view entity the viewer had before the replay.
   */
  Object saveHud();
  void restoreHud(Object saved);

  /**
   * Create the block entities of a loaded chunk, such as chests, signs and heads.
   */
  void tiles(int chunkX, int chunkZ);

  /**
   * Turn the local player at both ends of the tick and set the perspective.
   *
   * <p>The y position of the player is kept.
   */
  void look(ViewSample view);

  /**
   * Returns where the recorded camera is, including in third person.
   *
   * <p>Its direction and FOV come from {@code view}.
   */
  CameraPose eye(ViewSample view, float partial);

  /**
   * Whether the skins and models of the players in view are still loading.
   */
  boolean skinsPending();

  /**
   * Run the work other code gave to the client thread.
   *
   * <p>The replay's ticks do not do this on every version.
   */
  void runScheduled();

  /**
   * Remove all particles.
   *
   * <p>They remember a place in the block texture atlas, which changes with the resource packs.
   */
  void clearEffects();

  /**
   * Set animated textures to their state at a tick, no matter how it was reached.
   */
  void animations(int tick);
}
