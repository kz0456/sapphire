package dev.hcfopt.mixin;

import dev.hcfopt.EntityCollisions;
import net.minecraft.entity.Entity;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports every entity added to a chunk, so that a new boat or minecart is not missed by {@link EntityCollisions}.
 */
@Mixin(Chunk.class)
abstract class ChunkEntityMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), require = 0)
    private void hcfopt$entityAdded(Entity entity, CallbackInfo ci) {
        EntityCollisions.onChunkEntityAdded(entity);
    }
}
