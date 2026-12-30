package dev.replay.v;

import dev.replay.api.CameraPose;
import dev.replay.sound.SoundLookup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ITickableSound;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.entity.player.EntityPlayer;

public final class SoundAdapterImpl extends SoundLookup {
  @Override
  protected SoundPoolEntry pick(SoundEventAccessorComposite event) {
    return event.cloneEntry();
  }

  @Override
  protected void tick(ITickableSound sound) {
    sound.update();
  }

  /**
   * Moves the sound listener to the camera.
   *
   * <p>Vanilla only takes a player, who stands in the camera's place for this call.
   */
  @Override
  public void listener(CameraPose pose) {
    EntityPlayer player = Minecraft.getMinecraft().thePlayer;
    if (player == null) return;
    double x = player.posX, y = player.posY, z = player.posZ;
    float yaw = player.rotationYaw, pitch = player.rotationPitch;
    try {
      player.posX = pose.x;
      player.posY = pose.y - player.getEyeHeight();
      player.posZ = pose.z;
      player.rotationYaw = pose.yaw;
      player.rotationPitch = pose.pitch;
      Minecraft.getMinecraft().getSoundHandler().setListener(player, 1);
    } finally {
      player.posX = x;
      player.posY = y;
      player.posZ = z;
      player.rotationYaw = yaw;
      player.rotationPitch = pitch;
    }
  }
}
