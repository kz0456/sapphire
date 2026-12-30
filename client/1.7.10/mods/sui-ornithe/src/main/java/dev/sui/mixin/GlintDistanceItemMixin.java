package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.render.GlintDistance;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Removes the glint beyond the configured distance.
 *
 * <p>1.7.10 asks the stack wherever a glint is drawn: dropped and held items use hasEffect, and armor layers use
 * isItemEnchanted.
 */
@Mixin(ItemStack.class)
public abstract class GlintDistanceItemMixin {
  @ModifyReturnValue(method = "hasEffect", at = @At("RETURN"), require = 0)
  private boolean sui$keepGlint(boolean glint) {
    return glint && !GlintDistance.skip();
  }

  @ModifyReturnValue(method = "isItemEnchanted", at = @At("RETURN"), require = 0)
  private boolean sui$keepArmorGlint(boolean enchanted) {
    return enchanted && !GlintDistance.skipInWorld();
  }
}
