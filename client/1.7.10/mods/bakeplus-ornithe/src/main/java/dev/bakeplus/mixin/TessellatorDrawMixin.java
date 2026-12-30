package dev.bakeplus.mixin;

import dev.bakeplus.ItemMeshCache;
import net.minecraft.client.renderer.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Removes the strips of a glint that are not on the texel grid of the item while its list is compiled, see
 * {@link ItemMeshCache#glintStrips}.
 */
@Mixin(Tessellator.class)
public abstract class TessellatorDrawMixin {
    @Shadow private int[] rawBuffer;
    @Shadow private int rawBufferIndex;
    @Shadow private int vertexCount;
    @Shadow private int drawMode;

    @Inject(method = "draw", at = @At("HEAD"))
    private void bakeplus$keepGridQuads(CallbackInfoReturnable<Integer> cir) {
        int grid = ItemMeshCache.compilingGrid();
        if (grid == 0 || drawMode != 7 /* GL_QUADS */ || rawBuffer == null) {
            return;
        }
        try {
            int kept = ItemMeshCache.keepGridQuads(rawBuffer, rawBufferIndex, grid);
            rawBufferIndex = kept;
            vertexCount = kept / 8;
        } catch (Throwable t) {
            ItemMeshCache.fail(t);
        }
    }
}
