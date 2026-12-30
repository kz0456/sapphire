package dev.replay.mixin.play;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityOtherPlayerMP.class)
public interface OtherPlayerAccessor {
  @Accessor("otherPlayerMPPosRotationIncrements")
  int play$steps();
  @Accessor("otherPlayerMPPosRotationIncrements")
  void play$steps(int value);

  @Accessor("otherPlayerMPX")
  double play$toX();
  @Accessor("otherPlayerMPX")
  void play$toX(double value);

  @Accessor("otherPlayerMPY")
  double play$toY();
  @Accessor("otherPlayerMPY")
  void play$toY(double value);

  @Accessor("otherPlayerMPZ")
  double play$toZ();
  @Accessor("otherPlayerMPZ")
  void play$toZ(double value);

  @Accessor("otherPlayerMPYaw")
  double play$toYaw();
  @Accessor("otherPlayerMPYaw")
  void play$toYaw(double value);

  @Accessor("otherPlayerMPPitch")
  double play$toPitch();
  @Accessor("otherPlayerMPPitch")
  void play$toPitch(double value);
}
