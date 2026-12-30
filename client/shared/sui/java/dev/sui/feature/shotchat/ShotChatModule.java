package dev.sui.feature.shotchat;

import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;

/**
 * Replaces vanilla's "saved as" chat line with Sapphire's own line and action buttons, and can copy or shrink each new
 * screenshot.
 *
 * <p>Shown on the GENERAL settings tab. Writing the picture in the background ({@link ShotQueue}) and the hidden button
 * command ({@link ShotLinks}) work regardless of whether the module is enabled.
 */
public final class ShotChatModule extends FeatureModule {
  final Setting.Toggle fileName = grouped("Chat message", add(new Setting.Toggle("Include file name", false,
      "Adds the file name to the message; click it to open the picture.")));
  final Setting.Toggle viewButton = grouped("Chat message", add(new Setting.Toggle("View button", true,
      "A button that opens the picture.")));
  final Setting.Toggle browseButton = grouped("Chat message", add(new Setting.Toggle("Browse button", false,
      "A button that opens the screenshots folder.")));
  final Setting.Toggle clipboardButton = grouped("Chat message", add(new Setting.Toggle("Clipboard button", true,
      "A button that copies the picture itself.")));
  final Setting.Toggle shareButton = grouped("Chat message", add(new Setting.Toggle("Share button", true,
      "A button that uploads the picture to Sapphire (anyone with the link can see it) when clicked.")));
  final Setting.Toggle removeButton = grouped("Chat message", add(new Setting.Toggle("Remove button", true,
      "A button that deletes the picture from disk.")));
  final Setting.Toggle askBeforeRemoving = grouped("Chat message", add(new Setting.Toggle("Ask before removing", false,
      "Removing needs a second click within 10 seconds.")));
  final Setting.Toggle copyNew = grouped("After saving", add(new Setting.Toggle("Put new screenshots on clipboard", false,
      "Every new screenshot is copied right away.")));
  final Setting.Toggle shrink = grouped("After saving", add(new Setting.Toggle("Shrink PNG files", true,
      "Re-packs each screenshot smaller without touching a pixel.")));

  public ShotChatModule() {
    super("Screenshot Message Enhancer", true);
  }

  @Override
  public String category() {
    return "UTILITY";
  }

  /**
   * Returns the module, regardless of whether it is enabled. Button clicks on existing messages work while it is off.
   */
  static ShotChatModule find() {
    return Features.get(ShotChatModule.class);
  }

  /**
   * Returns the module if it is enabled, or null.
   */
  static ShotChatModule active() {
    ShotChatModule module = find();
    return module != null && module.enabled() ? module : null;
  }
}
