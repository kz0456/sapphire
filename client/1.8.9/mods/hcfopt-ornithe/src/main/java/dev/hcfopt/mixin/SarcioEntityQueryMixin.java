package dev.hcfopt.mixin;

import dev.hcfopt.EntityCollisions;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Skips the scan for nearby entities when none of them can add a box (see {@link EntityCollisions}).
 *
 * <p>Sarcio overwrites {@code World.getCollidingBoundingBoxes} and adds their boxes here.
 */
@Pseudo
@Mixin(targets = "dev.rdh.sarcio.util.EntityQuery", remap = false)
abstract class SarcioEntityQueryMixin {
    @Inject(method = "addCollisionBoxes", at = @At("HEAD"), cancellable = true, require = 0)
    private static void hcfopt$skipEntityScan(World world, Entity mover, AxisAlignedBB query, AxisAlignedBB collision, List<AxisAlignedBB> boxes, CallbackInfo ci) {
        if (EntityCollisions.skipEntityScan(world, mover)) ci.cancel();
    }
}
