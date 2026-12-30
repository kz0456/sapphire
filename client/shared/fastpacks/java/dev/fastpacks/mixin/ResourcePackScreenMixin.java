package dev.fastpacks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.fastpacks.gui.VanillaPacks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiResourcePackAvailable;
import net.minecraft.client.gui.GuiResourcePackSelected;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.resources.ResourcePackListEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Resizes the Vanilla screen's two list widgets and has each show a view instead of Minecraft's own
 * list: the left one the open folder's rows, the right one the selected packs without the always-on mod resources
 * entry. Minecraft still moves entries between its own complete lists, including when a compatibility dialog finishes
 * after initGui.
 */
@Mixin(GuiScreenResourcePacks.class)
public abstract class ResourcePackScreenMixin {
    @WrapOperation(method = "initGui", at = @At(value = "NEW", target = "net/minecraft/client/gui/GuiResourcePackAvailable"))
    private GuiResourcePackAvailable fastpacks$available(Minecraft mc, int width, int height,
            List<ResourcePackListEntry> entries, Operation<GuiResourcePackAvailable> original) {
        if (!((Object) this instanceof VanillaPacks)) return original.call(mc, width, height, entries);
        GuiResourcePackAvailable view = original.call(mc, width, height - 20, new ArrayList<ResourcePackListEntry>());
        ((VanillaPacks) (Object) this).setAvailableView(view);
        return view;
    }

    @WrapOperation(method = "initGui", at = @At(value = "NEW", target = "net/minecraft/client/gui/GuiResourcePackSelected"))
    private GuiResourcePackSelected fastpacks$selected(Minecraft mc, int width, int height,
            List<ResourcePackListEntry> entries, Operation<GuiResourcePackSelected> original) {
        if (!((Object) this instanceof VanillaPacks)) return original.call(mc, width, height, entries);
        VanillaPacks screen = (VanillaPacks) (Object) this;
        GuiResourcePackSelected view = original.call(mc, width, height - screen.selectedGap(), screen.visibleSelected(entries));
        screen.setSelectedView(view);
        return view;
    }
}
