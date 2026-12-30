package dev.replay.v;

import com.mojang.authlib.GameProfile;
import dev.replay.api.CameraPose;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

/**
 * An entity that stands where a free camera is.
 *
 * <p>Never part of the world. Its position is that of its eyes, like for the own player.
 */
final class CameraEntity extends EntityPlayer {
  CameraEntity(World world) {
    super(world, new GameProfile(new UUID(0, 0), "Camera"));
    noClip = true;
    yOffset = 1.62F;
  }

  void place(CameraPose pose) {
    setPosition(pose.x, pose.y, pose.z);
    lastTickPosX = prevPosX = posX;
    lastTickPosY = prevPosY = posY;
    lastTickPosZ = prevPosZ = posZ;
    prevRotationYaw = rotationYaw = prevRotationYawHead = rotationYawHead = pose.yaw;
    prevRotationPitch = rotationPitch = pose.pitch;
  }

  /**
   * Returns the eye height above the position, as this version counts it.
   */
  @Override
  public float getEyeHeight() {
    return 0;
  }

  @Override
  public void addChatMessage(IChatComponent message) {}

  @Override
  public boolean canCommandSenderUseCommand(int level, String command) {
    return false;
  }

  @Override
  public ChunkCoordinates getCommandSenderPosition() {
    return new ChunkCoordinates(0, 0, 0);
  }
}
