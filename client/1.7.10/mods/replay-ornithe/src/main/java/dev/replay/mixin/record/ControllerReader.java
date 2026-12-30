package dev.replay.mixin.record;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.world.WorldSettings$GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerControllerMP.class)
public interface ControllerReader {
  @Accessor("currentGameType")
  WorldSettings$GameType record$currentGameType();
}
