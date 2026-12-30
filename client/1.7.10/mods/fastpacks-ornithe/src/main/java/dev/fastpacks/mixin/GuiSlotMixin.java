package dev.fastpacks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.fastpacks.gui.Gl;
import dev.fastpacks.gui.VanillaPacks;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.renderer.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives the Vanilla pack screen's lists a dark panel instead of the dim dirt behind the rows and no
 * shadow strips at the edges, or nothing at all over the world with a transparent background. Every other list is left
 * alone.
 */
@Mixin(GuiSlot.class)
public abstract class GuiSlotMixin {
    @Shadow protected int left, right, top, bottom;

    @WrapOperation(method = "drawScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()I", ordinal = 0))
    private int fastpacks$panel(Tessellator tessellator, Operation<Integer> original) {
        int style = VanillaPacks.listStyle(this);
        if (style == VanillaPacks.PLAIN) return original.call(tessellator);
        ((BufferAccess) tessellator).fastpacks$setVertexCount(0);
        int result = original.call(tessellator);
        if (style == VanillaPacks.DARK) Gui.drawRect(left, top, right, bottom, 0x90000000);
        else VanillaPacks.clip(left, top, right, bottom);
        Gl.white();
        return result;
    }

    @WrapOperation(method = "drawScreen", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()I", ordinal = 1),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()I", ordinal = 2)})
    private int fastpacks$edges(Tessellator tessellator, Operation<Integer> original) {
        if (VanillaPacks.listStyle(this) == VanillaPacks.PLAIN) return original.call(tessellator);
        ((BufferAccess) tessellator).fastpacks$setVertexCount(0);
        return original.call(tessellator);
    }

    /**
     * Skips the rows that start below the list, which would otherwise show under it.
     */
    @WrapOperation(method = "drawSelectionBox", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiSlot;drawSlot(IIIILnet/minecraft/client/renderer/Tessellator;II)V"))
    private void fastpacks$rowsInside(GuiSlot list, int index, int x, int y, int height, Tessellator tessellator, int mouseX, int mouseY, Operation<Void> original) {
        if (y > bottom && VanillaPacks.listStyle(this) != VanillaPacks.PLAIN) return;
        original.call(list, index, x, y, height, tessellator, mouseX, mouseY);
    }

    @Inject(method = "overlayBackground", at = @At("HEAD"), cancellable = true)
    private void fastpacks$dirtStrips(int startY, int endY, int startAlpha, int endAlpha, CallbackInfo ci) {
        if (VanillaPacks.listStyle(this) != VanillaPacks.CLEAR) return;
        VanillaPacks.unclip();
        ci.cancel();
    }
}
