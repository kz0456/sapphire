package dev.sui.sapphire;

import net.minecraft.util.Session;

/**
 * Applies a session to the game.
 *
 * <p>The versions differ in which caches of the Minecraft profile belong to it.
 */
public interface SessionTarget {
  void sui$replaceSession(Session session);
}
