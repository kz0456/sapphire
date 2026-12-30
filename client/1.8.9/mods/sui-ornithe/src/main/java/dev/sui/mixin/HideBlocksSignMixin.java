package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.feature.hideblocks.HideBlocksModule;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hides signs and banners.
 *
 * <p>They already answer -1 as a block entity draws them, so a hidden one answers -2.
 */
@Mixin(BlockContainer.class)
public abstract class HideBlocksSignMixin {
  @ModifyReturnValue(method = "getRenderType", at = @At("RETURN"), require = 0)
  private int sui$hide(int type) {
    return type == -1 && HideBlocksModule.hides((Block) (Object) this) ? -2 : type;
  }
}
