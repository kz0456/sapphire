package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.replay.v.ReplaySession;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = PlayerControllerMP.class, priority = 2000)
public abstract class PlayerControllerMixin {
  /**
   * Lets the recording decide when an item is let go, not the keys.
   */
  @WrapMethod(method = "onStoppedUsingItem")
  private void play$release(EntityPlayer player, Operation<Void> original) {
    if (!ReplayState.scene) original.call(player);
  }

  /**
   * Uses the name and skin of the recorded player.
   */
  @WrapOperation(method = "createPlayer", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/Minecraft;getSession()Lnet/minecraft/util/Session;"))
  private Session play$recorded(Minecraft mc, Operation<Session> original) {
    Session own = original.call(mc);
    return ReplayState.active && ReplaySession.current != null ? ReplaySession.current : own;
  }
}
