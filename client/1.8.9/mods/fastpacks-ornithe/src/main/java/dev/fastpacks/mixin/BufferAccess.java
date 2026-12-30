package dev.fastpacks.mixin;

import net.minecraft.client.renderer.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Empties the buffer about to be drawn, which skips a list's dirt background.
 */
@Mixin(WorldRenderer.class)
public interface BufferAccess {
    @Accessor("vertexCount")
    void fastpacks$setVertexCount(int count);
}
