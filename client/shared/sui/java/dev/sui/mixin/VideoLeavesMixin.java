package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.block.BlockLeaves;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Applies the Leaves setting, which is 0 to follow Graphics, 1 for fast (solid) or 2 for fancy (transparent).
 */
@Mixin(BlockLeaves.class)
public abstract class VideoLeavesMixin {
  @ModifyVariable(method = "setGraphicsLevel", at = @At("HEAD"), argsOnly = true, require = 0)
  private boolean sui$leaves(boolean fancy) {
    int mode = GlobalOptions.leavesMode;
    return mode == 0 ? fancy : mode == 2;
  }
}
