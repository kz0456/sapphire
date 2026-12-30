package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.customcolors.cit.CitIcons;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
public abstract class CcItemIconMixin {
    @ModifyReturnValue(method = "getIconIndex", at = @At("RETURN"), require = 0)
    private IIcon customcolors$customIcon(IIcon icon) {
        return CitIcons.icon((ItemStack) (Object) this, icon, 0);
    }
}
