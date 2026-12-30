package dev.fastpacks.mixin;

import net.minecraft.client.resources.ResourcePackListEntryFound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shows only the name of a pack in a folder.
 *
 * <p>Its path, such as "block overlays/Pack.zip", is what the options use to find it again.
 */
@Mixin(ResourcePackListEntryFound.class)
public abstract class PackEntryNameMixin {
    @Inject(method = "m_03187012", at = @At("RETURN"), cancellable = true, require = 0)
    private void fastpacks$shortName(CallbackInfoReturnable<String> cir) {
        String name = cir.getReturnValue();
        int slash = name == null ? -1 : name.lastIndexOf('/');
        if (slash >= 0 && slash < name.length() - 1) cir.setReturnValue(name.substring(slash + 1));
    }
}
