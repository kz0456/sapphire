package dev.replay.adapter;

import dev.replay.api.CameraPose;
import dev.replay.api.ViewOptions;
import net.minecraft.client.shader.Framebuffer;

/**
 * Draws the world and the overlay.
 *
 * <p>Must be used from the client thread.
 */
public interface RenderAdapter {
  /**
   * Swap the display size, the main framebuffer, the screen and the options.
   *
   * @param view Which parts are drawn.
   */
  SavedView beginScene(Framebuffer target, int guiScale, ViewOptions view);

  /**
   * Draw the world.
   *
   * @param poseOrNull The camera pose, or null for the player's view.
   */
  void renderWorld(float partial, CameraPose poseOrNull, boolean overlay);

  /**
   * Draw only the HUD, the chat and the recorded screen.
   */
  void renderOverlay(float partial);
  void endScene(SavedView v);

  /**
   * Returns how many sections in the visible range are still queued, building or uploading, or -1 if unknown.
   */
  int terrainPending();

  /**
   * Force a new visibility pass.
   */
  void terrainDirty();
  Framebuffer newTarget(int w, int h, boolean depth);
  int maxSize();
}
