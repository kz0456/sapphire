package dev.customcolors.mixin;

import dev.customcolors.cit.CitMatch;
import dev.customcolors.cit.CitMemo;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Stores the custom item rules a stack matched.
 */
@Mixin(ItemStack.class)
public abstract class CcItemStackMixin implements CitMemo {
    @Unique
    private CitMatch customcolors$match;

    @Override
    public CitMatch customcolors$match() {
        return customcolors$match;
    }

    @Override
    public void customcolors$match(CitMatch match) {
        customcolors$match = match;
    }
}
