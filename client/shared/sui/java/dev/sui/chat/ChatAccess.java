package dev.sui.chat;

/**
 * Gives the chat screen the message under the mouse, and the HUD editor the newest lines.
 *
 * <p>Implemented by the chat mixin.
 */
public interface ChatAccess {
  /**
   * Returns the full text of the chat message at a (raw LWJGL) mouse position, or null when the mouse is not over a
   * line.
   */
  String sui$messageAt(int rawMouseX, int rawMouseY);

  /**
   * Returns the newest lines as they are drawn, newest first.
   */
  java.util.List<String> sui$newest(int count);
}
