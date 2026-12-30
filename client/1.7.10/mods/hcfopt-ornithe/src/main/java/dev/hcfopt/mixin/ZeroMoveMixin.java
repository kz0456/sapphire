package dev.hcfopt.mixin;

import dev.hcfopt.ZeroMoves;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

/**
 * Skips the collision query of a move by exactly zero (see {@link ZeroMoves}).
 *
 * <p>The trailing x, y and z are moveEntity's own parameters at the call, after the cobweb slowdown and the sneak-edge
 * trimming.
 */
@Mixin(Entity.class)
abstract class ZeroMoveMixin {
    @SuppressWarnings("rawtypes")
    @Redirect(method = "moveEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getCollidingBoundingBoxes(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/AxisAlignedBB;)Ljava/util/List;"), require = 0)
    private List hcfopt$zeroMove(World world, Entity mover, AxisAlignedBB box, double x, double y, double z) {
        return ZeroMoves.query(world, mover, box, x, y, z);
    }
}
