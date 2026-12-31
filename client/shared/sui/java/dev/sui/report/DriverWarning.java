package dev.sui.report;

import dev.sapphire.desktop.GraphicsDriver;
import dev.sapphire.desktop.LinuxDialogs;
import dev.sapphire.text.T;

/**
 * Tells the player when Linux has no Vulkan driver for the graphics card.
 */
public final class DriverWarning {
  private DriverWarning() {}

  public static void register() {
    GraphicsDriver.missing = playable -> LinuxDialogs.warn("Sapphire", playable
        ? T.t("No Vulkan driver was found for your graphics card. The game will be very slow until you install one.")
        : T.t("Vulkan could not start. Install or update the driver of your graphics card."));
  }
}
