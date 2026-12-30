package dev.fastpacks.mixin;

import dev.fastpacks.gui.HoverPreviews;
import net.minecraft.client.resources.ResourcePackListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports the pack rows on screen and whether the pointer is over them, for the preview card.
 *
 * <p>Only done for packs of the format this version reads.
 */
@Mixin(ResourcePackListEntry.class)
public abstract class PackEntryDrawMixin {
    @Shadow protected abstract int m_17363313();

    @Inject(method = "drawEntry", at = @At("HEAD"))
    private void fastpacks$preview(int slot, int x, int y, int listWidth, int slotHeight, int mouseX, int mouseY, boolean hovered,
            CallbackInfo ci) {
        if (m_17363313() == 1) HoverPreviews.row(this, x, y, hovered);
    }
}
