package dev.sui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiKeyBindingList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drops the empty slots at the end of the controls list.
 *
 * <p>Vanilla sizes the list as keys plus registered categories, and drawing it crashes when a mod registers a category
 * that no key uses.
 */
@Mixin(GuiKeyBindingList.class)
public abstract class GuiKeyBindingListMixin {
  @Shadow @Final @Mutable private net.minecraft.client.gui.GuiListExtended$IGuiListEntry[] listEntries;
  @Shadow private int maxListLabelWidth;

  @Inject(method = "<init>", at = @At("RETURN"), require = 0)
  private void sui$dropEmptyEntries(GuiControls controls, Minecraft mc, CallbackInfo ci) {
    // the names start this far left of the middle, so a long one would push all of them off a small screen
    maxListLabelWidth = Math.min(maxListLabelWidth, controls.width / 2 - 38);
    int kept = 0;
    for (net.minecraft.client.gui.GuiListExtended$IGuiListEntry entry : listEntries) if (entry != null) kept++;
    if (kept == listEntries.length) return;
    net.minecraft.client.gui.GuiListExtended$IGuiListEntry[] compact = new net.minecraft.client.gui.GuiListExtended$IGuiListEntry[kept];
    int i = 0;
    for (net.minecraft.client.gui.GuiListExtended$IGuiListEntry entry : listEntries) if (entry != null) compact[i++] = entry;
    listEntries = compact;
  }
}
