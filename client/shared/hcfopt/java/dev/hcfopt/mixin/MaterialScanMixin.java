package dev.hcfopt.mixin;

import dev.hcfopt.MaterialScans;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Remembers the water and lava checks of the client world until a block changes, see {@link MaterialScans}.
 */
@Mixin(World.class)
abstract class MaterialScanMixin {
    @Inject(method = "handleMaterialAcceleration", at = @At("HEAD"), cancellable = true, require = 0)
    private void hcfopt$rememberedWaterScan(AxisAlignedBB bb, Material material, Entity entity, CallbackInfoReturnable<Boolean> cir) {
        World self = (World) (Object) this;
        if (MaterialScans.usable(self)) cir.setReturnValue(MaterialScans.accelerate(self, bb, material, entity));
    }

    @Inject(method = "isMaterialInBB", at = @At("HEAD"), cancellable = true, require = 0)
    private void hcfopt$rememberedMaterialScan(AxisAlignedBB bb, Material material, CallbackInfoReturnable<Boolean> cir) {
        World self = (World) (Object) this;
        if (MaterialScans.usable(self)) cir.setReturnValue(MaterialScans.inBox(self, bb, material));
    }
}
