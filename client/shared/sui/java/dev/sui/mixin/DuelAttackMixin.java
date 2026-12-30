package dev.sui.mixin;

import dev.sapphire.replay.ReplayState;
import dev.sui.feature.duelinfo.DuelInfoModule;
import dev.sui.feature.duelinfo.DuelTracker;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts every attack the game sends for Duel info, whether it came from a click or a held button.
 */
@Mixin(PlayerControllerMP.class)
public abstract class DuelAttackMixin {
  @Inject(method = "attackEntity", at = @At("HEAD"), require = 0)
  private void sui$duelAttack(EntityPlayer player, Entity target, CallbackInfo ci) {
    if (DuelInfoModule.on && !ReplayState.active) DuelTracker.INSTANCE.attacked(target);
  }
}
