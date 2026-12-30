package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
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
  @Shadow public boolean isRemote;
  @Shadow public abstract Block getBlock(int x, int y, int z);

  @Inject(method = "setBlock(IIILnet/minecraft/block/Block;II)Z", at = @At("RETURN"))
  private void record$block(int x, int y, int z, Block block, int meta, int flags, CallbackInfoReturnable<Boolean> ci) {
    if (this.isRemote && ci.getReturnValueZ() && RecordHooks.on())
      RecordHooks.block(x, y, z, Block.getIdFromBlock(block) << 4 | meta & 15, flags);
  }

  @Inject(method = "setBlockMetadataWithNotify", at = @At("RETURN"))
  private void record$meta(int x, int y, int z, int meta, int flags, CallbackInfoReturnable<Boolean> ci) {
    if (this.isRemote && ci.getReturnValueZ() && RecordHooks.on())
      RecordHooks.block(x, y, z, Block.getIdFromBlock(getBlock(x, y, z)) << 4 | meta & 15, flags);
  }

  @Inject(method = "playAuxSFXAtEntity", at = @At("HEAD"))
  private void record$effect(EntityPlayer player, int type, int x, int y, int z, int data, CallbackInfo ci) {
    if (this.isRemote) RecordHooks.effect(type, x, y, z, data);
  }

  @Inject(method = "destroyBlockInWorldPartially", at = @At("HEAD"))
  private void record$crack(int breaker, int x, int y, int z, int stage, CallbackInfo ci) {
    if (this.isRemote) RecordHooks.crack(breaker, x, y, z, stage);
  }
}
