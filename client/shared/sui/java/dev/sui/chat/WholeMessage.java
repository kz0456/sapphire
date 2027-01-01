package dev.sui.chat;

import net.minecraft.util.IChatComponent;

/**
 * Lets a wrapped line of chat name the message it is a part of.
 *
 * <p>Implemented by the chat line mixin.
 */
public interface WholeMessage {
  /**
   * Returns the message, or null for a line that was just added.
   */
  IChatComponent sui$whole();

  void sui$whole(IChatComponent message);
}
