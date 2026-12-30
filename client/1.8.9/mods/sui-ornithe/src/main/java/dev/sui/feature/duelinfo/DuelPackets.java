package dev.sui.feature.duelinfo;

import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S28PacketEffect;
import net.minecraft.util.BlockPos;

/**
 * Reads the hurt, death, swing, critical and potion splash packets once the game has applied them.
 */
public final class DuelPackets {
  private static final int HURT = 2, DEATH = 3, SWING = 0, CRIT = 4, POTION_BREAK = 2002;

  private DuelPackets() {}

  public static void status(S19PacketEntityStatus packet) {
    if (!DuelInfoModule.on || packet == null || ReplayState.active) return;
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.theWorld == null) return;
      int op = packet.getOpCode();
      if (op != HURT && op != DEATH) return;
      Entity entity = packet.getEntity(mc.theWorld);
      if (op == HURT) DuelTracker.INSTANCE.hurt(entity);
      else DuelTracker.INSTANCE.died(entity);
    } catch (Throwable error) {
      Sui.reportOnce("duel info status", error);
    }
  }

  /**
   * Invoked for a world effect, where a breaking potion is the splash every nearby player sees.
   */
  public static void effect(S28PacketEffect packet) {
    if (!DuelInfoModule.on || packet == null || ReplayState.active) return;
    try {
      if (packet.getSoundType() != POTION_BREAK || packet.getSoundPos() == null) return;
      BlockPos pos = packet.getSoundPos();
      DuelTracker.INSTANCE.splash(pos.getX(), pos.getY(), pos.getZ(), packet.getSoundData());
    } catch (Throwable error) {
      Sui.reportOnce("duel info effect", error);
    }
  }

  public static void animation(S0BPacketAnimation packet) {
    if (!DuelInfoModule.on || packet == null || ReplayState.active) return;
    try {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.theWorld == null) return;
      int type = packet.getAnimationType();
      if (type != SWING && type != CRIT) return;
      Entity entity = mc.theWorld.getEntityByID(packet.getEntityID());
      if (type == SWING) DuelTracker.INSTANCE.swing(entity);
      else DuelTracker.INSTANCE.crit(entity);
    } catch (Throwable error) {
      Sui.reportOnce("duel info animation", error);
    }
  }
}
