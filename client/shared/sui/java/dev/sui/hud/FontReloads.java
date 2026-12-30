package dev.sui.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;

/**
 * Counts resource reloads while the game runs.
 *
 * <p>A resource pack can change the widths of glyphs, so text measured before a reload is measured again.
 */
public final class FontReloads {
  private static volatile int count;
  private static boolean listening;

  private FontReloads() {}

  /**
   * Returns a number that increases with every resource reload, after the game's font has read its new sheet.
   */
  public static int count() {
    return count;
  }

  /**
   * Start listening once the resource manager exists.
   *
   * <p>This can be called in any client tick, as the game's font listens before this.
   */
  static void listen(Minecraft mc) {
    if (listening || mc == null) return;
    IResourceManager manager = mc.getResourceManager();
    if (!(manager instanceof IReloadableResourceManager)) return;
    listening = true;
    ((IReloadableResourceManager) manager).registerReloadListener(new IResourceManagerReloadListener() {
      @Override public void onResourceManagerReload(IResourceManager ignored) {
        reloaded();
      }
    });
  }

  static void reloaded() {
    count++;
    HudCache.dirty = true;
  }
}
