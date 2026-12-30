package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Records what the client's world does by itself, without the server.
 */
@Mixin(World.class)
public abstract class WorldMixin {
  @Shadow @Final public boolean isRemote;

  @Inject(method = "setBlockState(Lnet/minecraft/util/BlockPos;Lnet/minecraft/block/state/IBlockState;I)Z", at = @At("RETURN"))
  private void record$block(BlockPos at, IBlockState state, int flags, CallbackInfoReturnable<Boolean> ci) {
    if (this.isRemote && ci.getReturnValueZ() && RecordHooks.on())
      RecordHooks.block(at.getX(), at.getY(), at.getZ(), Block.getStateId(state), flags);
  }

  @Inject(method = "playAuxSFXAtEntity", at = @At("HEAD"))
  private void record$effect(EntityPlayer player, int type, BlockPos at, int data, CallbackInfo ci) {
    if (this.isRemote) RecordHooks.effect(type, at.getX(), at.getY(), at.getZ(), data);
  }

  @Inject(method = "sendBlockBreakProgress", at = @At("HEAD"))
  private void record$crack(int breaker, BlockPos at, int stage, CallbackInfo ci) {
    if (this.isRemote) RecordHooks.crack(breaker, at.getX(), at.getY(), at.getZ(), stage);
  }
}
