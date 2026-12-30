package dev.fastpacks.mixin;

import dev.fastpacks.gui.HoverPreviews;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.ResourcePackListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the pack preview card which rows are on screen and whether the pointer is over them.
 */
@Mixin(ResourcePackListEntry.class)
public abstract class PackEntryDrawMixin {
    @Inject(method = "drawEntry", at = @At("HEAD"))
    private void fastpacks$preview(int slot, int x, int y, int listWidth, int slotHeight, Tessellator tessellator, int mouseX, int mouseY,
            boolean hovered, CallbackInfo ci) {
        HoverPreviews.row(this, x, y, hovered);
    }
}
