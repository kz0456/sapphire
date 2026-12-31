package dev.sapphire.desktop;

import java.util.function.Consumer;

/**
 * Passes what the renderer finds out about the graphics driver to the mod that tells the player, which has the
 * translations.
 */
public final class GraphicsDriver {
  private GraphicsDriver() {}

  /**
   * Invoked when Linux has no working Vulkan driver for the graphics card. The argument is whether the game can still
   * run, on the processor. The game waits until this returns.
   */
  public static volatile Consumer<Boolean> missing = playable -> {};

  /**
   * Whether this is the name of Mesa's driver that draws on the processor.
   */
  public static boolean software(String device) {
    return device.startsWith("llvmpipe");
  }
}
