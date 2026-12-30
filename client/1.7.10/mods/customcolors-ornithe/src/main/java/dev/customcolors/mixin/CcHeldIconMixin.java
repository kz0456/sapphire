package dev.customcolors.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.customcolors.cit.CitIcons;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({EntityLivingBase.class, EntityPlayer.class})
public abstract class CcHeldIconMixin {
    @ModifyReturnValue(method = "getItemIcon", at = @At("RETURN"), require = 0)
    private IIcon customcolors$customHeld(IIcon icon, ItemStack stack, int pass) {
        return CitIcons.icon(stack, icon, pass);
    }
}
