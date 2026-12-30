package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = PlayerControllerMP.class, priority = 2000)
public abstract class PlayerControllerMixin {
  /**
   * Lets the recording decide when an item is let go, not the keys.
   */
  @WrapMethod(method = "onStoppedUsingItem")
  private void play$release(EntityPlayer player, Operation<Void> original) {
    if (!ReplayState.scene) original.call(player);
  }
}
