package dev.replay.v;

import com.mojang.authlib.GameProfile;
import dev.replay.api.CameraPose;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/**
 * An entity that stands where a free camera is.
 *
 * <p>Never part of the world.
 */
final class CameraEntity extends EntityPlayer {
  private static final float EYES = 1.62F;

  CameraEntity(World world) {
    super(world, new GameProfile(new UUID(0, 0), "Camera"));
    noClip = true;
  }

  void place(CameraPose pose) {
    setPosition(pose.x, pose.y - EYES, pose.z);
    lastTickPosX = prevPosX = posX;
    lastTickPosY = prevPosY = posY;
    lastTickPosZ = prevPosZ = posZ;
    prevRotationYaw = rotationYaw = prevRotationYawHead = rotationYawHead = pose.yaw;
    prevRotationPitch = rotationPitch = pose.pitch;
  }

  @Override
  public float getEyeHeight() {
    return EYES;
  }

  @Override
  public boolean isSpectator() {
    return true;
  }
}
