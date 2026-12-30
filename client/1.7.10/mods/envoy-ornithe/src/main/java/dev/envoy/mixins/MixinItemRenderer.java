package dev.envoy.mixins;

import dev.envoy.render.GlintRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the colored glint of held items.
 *
 * <p>On 1.8.9, this is part of {@code RenderItem.renderItem}.
 */
@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer {
    private static final String RENDER_ITEM = "renderItem(Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/item/ItemStack;I)V";

    private ItemStack envoy$glintStack;

    @Inject(method = RENDER_ITEM, at = @At("HEAD"), require = 0)
    private void envoy$noteHeldStack(EntityLivingBase holder, ItemStack stack, int pass, CallbackInfo callback) {
        this.envoy$glintStack = pass == 0 && GlintRenderer.wants(stack) ? stack : null;
    }

    /**
     * Draw the item.
     *
     * <p>The first call of renderItemIn2D is the item, and the two after it are vanilla's glint.
     */
    @Redirect(method = RENDER_ITEM, require = 0,
        at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemIn2D(Lnet/minecraft/client/renderer/Tessellator;FFFFIIF)V"))
    private void envoy$drawItemThenGlint(Tessellator tessellator, float maxU, float minV, float minU, float maxV,
                                          int width, int height, float thickness) {
        ItemRenderer.renderItemIn2D(tessellator, maxU, minV, minU, maxV, width, height, thickness);
        ItemStack stack = this.envoy$glintStack;
        if (stack != null) {
            GlintRenderer.meshGlint(tessellator, Minecraft.getMinecraft().getTextureManager(), stack, thickness);
        }
    }
}
