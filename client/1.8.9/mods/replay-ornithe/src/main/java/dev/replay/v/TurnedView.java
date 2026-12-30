package dev.replay.v;

import dev.replay.play.PlayScene;
import dev.replay.render.Scene;
import net.minecraft.entity.Entity;

/**
 * Applies the freelook turn of the recorded camera to the player while the camera is set up.
 */
public final class TurnedView {
  private TurnedView() {}

  /**
   * Turns the entity.
   *
   * @return The changed entity, or null when nothing was changed.
   */
  public static Entity begin(Entity entity) {
    if (entity == null || !Scene.turned()) return null;
    turn(entity, PlayScene.view.yawOffset, PlayScene.view.pitchOffset);
    return entity;
  }

  public static void end(Entity entity) {
    if (entity != null) turn(entity, -PlayScene.view.yawOffset, -PlayScene.view.pitchOffset);
  }

  private static void turn(Entity entity, float yaw, float pitch) {
    entity.rotationYaw += yaw;
    entity.prevRotationYaw += yaw;
    entity.rotationPitch += pitch;
    entity.prevRotationPitch += pitch;
  }
}
