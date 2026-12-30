package dev.replay.v;

import net.minecraft.util.MovementInput;

/**
 * An input that never moves the player, as the recorded positions do.
 */
final class StillInput extends MovementInput {
  @Override
  public void updatePlayerMoveState() {}
}
