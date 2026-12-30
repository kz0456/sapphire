package dev.replay.mixin.play;

import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityLivingBase.class)
public interface LivingAccessor {
  @Accessor("newPosRotationIncrements")
  int play$newPosRotationIncrements();
  @Accessor("newPosRotationIncrements")
  void play$newPosRotationIncrements(int value);

  @Accessor("newPosX")
  double play$newPosX();
  @Accessor("newPosX")
  void play$newPosX(double value);

  @Accessor("newPosY")
  double play$newPosY();
  @Accessor("newPosY")
  void play$newPosY(double value);

  @Accessor("newPosZ")
  double play$newPosZ();
  @Accessor("newPosZ")
  void play$newPosZ(double value);

  @Accessor("newRotationYaw")
  double play$newRotationYaw();
  @Accessor("newRotationYaw")
  void play$newRotationYaw(double value);

  @Accessor("newRotationPitch")
  double play$newRotationPitch();
  @Accessor("newRotationPitch")
  void play$newRotationPitch(double value);
}
