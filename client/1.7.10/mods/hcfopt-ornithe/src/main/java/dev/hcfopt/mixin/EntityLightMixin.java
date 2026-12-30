package dev.hcfopt.mixin;

import dev.hcfopt.EntityLight;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
abstract class EntityLightMixin {
    @Redirect(method = "getBrightnessForRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getLightBrightnessForSkyBlocks(IIII)I"), require = 0)
    private int hcfopt$entityLight(World world, int x, int y, int z, int minimum) {
        return EntityLight.packed(world, x, y, z, minimum);
    }
}
