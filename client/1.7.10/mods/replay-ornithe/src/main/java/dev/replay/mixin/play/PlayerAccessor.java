package dev.replay.mixin.play;

import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityPlayer.class)
public interface PlayerAccessor {
  @Accessor("itemInUseCount")
  void play$itemInUseCount(int value);
}
