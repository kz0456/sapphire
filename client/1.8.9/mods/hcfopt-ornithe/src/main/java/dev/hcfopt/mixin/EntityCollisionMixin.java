package dev.hcfopt.mixin;

import dev.hcfopt.EntityCollisions;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;

/**
 * Leaves nearby entities out of a client collision query when none of them can add a box (see
 * {@link EntityCollisions}).
 *
 * <p>Sarcio replaces this method, and {@code SarcioEntityQueryMixin} covers its version.
 */
@Mixin(value = World.class, priority = 1010)
abstract class EntityCollisionMixin {
    @Redirect(method = "getCollidingBoundingBoxes", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getEntitiesWithinAABBExcludingEntity(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/AxisAlignedBB;)Ljava/util/List;"), require = 0)
    private List<Entity> hcfopt$skipEntityScan(World world, Entity mover, AxisAlignedBB box) {
        return EntityCollisions.skipEntityScan(world, mover) ? Collections.<Entity>emptyList() : world.getEntitiesWithinAABBExcludingEntity(mover, box);
    }
}
