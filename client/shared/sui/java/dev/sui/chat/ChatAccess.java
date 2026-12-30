package dev.sui.chat;

/**
 * Lets the chat screen ask which message is under the mouse.
 *
 * <p>Implemented by the chat mixin.
 */
public interface ChatAccess {
  /**
   * Returns the full text of the chat message at a (raw LWJGL) mouse position, or null when the mouse is not over a
   * line.
   */
  String sui$messageAt(int rawMouseX, int rawMouseY);
}
