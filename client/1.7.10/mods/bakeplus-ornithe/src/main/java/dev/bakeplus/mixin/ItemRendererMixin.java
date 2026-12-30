package dev.bakeplus.mixin;

import dev.bakeplus.ItemMeshCache;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the 3D item mesh from a display list instead of rebuilding it every frame, see {@link ItemMeshCache}.
 *
 * <p>This is a plain inject, as wrapping the method boxes all eight arguments on every call.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "renderItemIn2D(Lnet/minecraft/client/renderer/Tessellator;FFFFIIF)V", at = @At("HEAD"), cancellable = true)
    private static void bakeplus$cachedMesh(Tessellator tessellator, float maxU, float minV, float minU, float maxV,
                                           int width, int height, float thickness, CallbackInfo ci) {
        ItemMeshCache.recoverIfInterrupted();
        // a translated tessellator would write its offset into the list. the game never does this
        TessellatorAccessor offsets = (TessellatorAccessor) tessellator;
        if (offsets.bakeplus$xOffset() != 0.0D || offsets.bakeplus$yOffset() != 0.0D || offsets.bakeplus$zOffset() != 0.0D) {
            return;
        }
        // a glint over the item just drawn only needs the strips on the texel grid of that item
        int grid = ItemMeshCache.glintGrid(maxU, minV, minU, maxV, width, height, thickness);
        int list = ItemMeshCache.find(maxU, minV, minU, maxV, width, height, thickness, grid);
        if (list != 0) {
            GL11.glCallList(list);
            ci.cancel();
            return;
        }
        // the game's own method now builds the mesh into a new list, and RETURN closes it and draws it
        try {
            ItemMeshCache.begin(maxU, minV, minU, maxV, width, height, thickness, grid);
        } catch (Throwable t) {
            ItemMeshCache.fail(t);
        }
    }

    @Inject(method = "renderItemIn2D(Lnet/minecraft/client/renderer/Tessellator;FFFFIIF)V", at = @At("RETURN"))
    private static void bakeplus$closeMesh(Tessellator tessellator, float maxU, float minV, float minU, float maxV,
                                          int width, int height, float thickness, CallbackInfo ci) {
        int list = ItemMeshCache.compiledList();
        if (list == 0) {
            return;
        }
        try {
            ItemMeshCache.end();
            GL11.glCallList(list);
        } catch (Throwable t) {
            ItemMeshCache.fail(t);
        }
    }
}
