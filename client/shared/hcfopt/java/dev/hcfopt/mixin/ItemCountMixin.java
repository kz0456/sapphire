package dev.hcfopt.mixin;

import dev.hcfopt.HcfOptHooks;
import net.minecraft.client.renderer.entity.RenderItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Avoids formatting the count of every stack in every frame. The label and font are still chosen by vanilla.
 */
@Mixin(RenderItem.class)
abstract class ItemCountMixin {
    @Unique private static final String[] hcfopt$counts = new String[65];

    static {
        for (int i = 0; i < hcfopt$counts.length; i++) hcfopt$counts[i] = Integer.toString(i);
    }

    @Redirect(method = HcfOptHooks.ITEM_OVERLAY,
        at = @At(value = "INVOKE", target = "Ljava/lang/String;valueOf(I)Ljava/lang/String;"), require = 1)
    private String hcfopt$stackCount(int count) {
        return count >= 0 && count < hcfopt$counts.length ? hcfopt$counts[count] : Integer.toString(count);
    }
}
