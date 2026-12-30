package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.feature.hideblocks.HideBlocksModule;
import net.minecraft.block.Block;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides blocks by giving them a render type of -1, which is how the game marks a block that draws nothing.
 */
@Mixin(Block.class)
public abstract class HideBlocksBlockMixin {
  @ModifyReturnValue(method = "getRenderType", at = @At("RETURN"), require = 0)
  private int sui$hide(int type) {
    return HideBlocksModule.hides((Block) (Object) this) ? -1 : type;
  }

  /**
   * Draws the face next to a hidden full block, which would normally be covered.
   */
  @ModifyReturnValue(method = "shouldSideBeRendered", at = @At("RETURN"), require = 0)
  private boolean sui$revealSide(boolean render, IBlockAccess world, BlockPos pos, net.minecraft.util.EnumFacing side) {
    return render || (HideBlocksModule.anySolid() && HideBlocksModule.hides(world.getBlockState(pos).getBlock()));
  }
}
