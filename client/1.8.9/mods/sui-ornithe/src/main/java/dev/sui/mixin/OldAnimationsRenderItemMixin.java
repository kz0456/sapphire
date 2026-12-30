package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.feature.oldanimations.LegacyGlint;
import dev.sui.feature.oldanimations.OldAnimationsHooks;
import dev.sui.feature.oldanimations.OldAnimationsModule;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the 1.7 item angles in first person and the 1.7 enchantment glint.
 */
@Mixin(RenderItem.class)
public abstract class OldAnimationsRenderItemMixin {
  @Shadow @Final private static ResourceLocation RES_ITEM_GLINT;
  @Shadow @Final private TextureManager textureManager;
  @Shadow public float zLevel;
  @Shadow protected abstract void renderModel(IBakedModel model, int color);

  @Unique private boolean sui$renderingGui;

  /**
   * Skips vanilla's transform when the 1.7 one was applied.
   */
  @WrapWithCondition(method = "renderItemModelTransform(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resources/model/IBakedModel;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms;applyTransform(Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;)V"),
      require = 0)
  private boolean sui$oldFirstPerson(ItemCameraTransforms transforms, ItemCameraTransforms.TransformType type,
      @Local(argsOnly = true, ordinal = 0) ItemStack stack, @Local(argsOnly = true) IBakedModel model) {
    try {
      return !(type == ItemCameraTransforms.TransformType.FIRST_PERSON && OldAnimationsHooks.applyFirstPerson(stack, model));
    } catch (Throwable ignored) { return true; }
  }

  /**
   * Draws the 1.7 glint on models in the world and in the hand.
   */
  @Inject(method = "renderEffect", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$oldGlint(IBakedModel model, CallbackInfo ci) {
    try {
      OldAnimationsModule m = OldAnimationsModule.active();
      if (m == null || !m.glintRendering.get()) return;
      if (sui$renderingGui) {
        if (GL11.glIsEnabled(GL11.GL_DEPTH_TEST)) ci.cancel();
        return;
      }
      IBakedModel itemSpace = LegacyGlint.itemSpaceModel(model);
      ci.cancel();
      GlStateManager.depthMask(false);
      GlStateManager.depthFunc(514);
      GlStateManager.disableLighting();
      GlStateManager.blendFunc(768, 1);
      this.textureManager.bindTexture(RES_ITEM_GLINT);
      GlStateManager.matrixMode(5890);
      long now = net.minecraft.client.Minecraft.getSystemTime();
      for (int i = 0; i < 2; i++) {
        GlStateManager.pushMatrix();
        float shift = LegacyGlint.scroll(now, i) * 8.0f;
        GlStateManager.scale(0.125f, 0.125f, 0.125f);
        GlStateManager.translate(i == 0 ? shift : -shift, 0.0f, 0.0f);
        GlStateManager.rotate(i == 0 ? -50.0f : 10.0f, 0.0f, 0.0f, 1.0f);
        this.renderModel(itemSpace, LegacyGlint.GLINT_COLOR);
        GlStateManager.popMatrix();
      }
      GlStateManager.matrixMode(5888);
      GlStateManager.blendFunc(770, 771);
      GlStateManager.enableLighting();
      GlStateManager.depthFunc(515);
      GlStateManager.depthMask(true);
      this.textureManager.bindTexture(TextureMap.locationBlocksTexture);
    } catch (Throwable ignored) { }
  }

  /**
   * Marks the model draw inside renderItemIntoGUI as a GUI draw for the glint.
   */
  @WrapOperation(method = "renderItemIntoGUI",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RenderItem;renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resources/model/IBakedModel;)V"),
      require = 0)
  private void sui$markGui(RenderItem instance, ItemStack stack, IBakedModel model, Operation<Void> original) {
    sui$renderingGui = true;
    try { original.call(instance, stack, model); } finally { sui$renderingGui = false; }
  }

  /**
   * Draws the flat 1.7 glint on GUI items.
   */
  @Inject(method = "renderItemIntoGUI", at = @At("TAIL"), require = 0)
  private void sui$oldGuiGlint(ItemStack stack, int x, int y, CallbackInfo ci) {
    try {
      OldAnimationsModule m = OldAnimationsModule.active();
      if (m == null || !m.glintRendering.get() || stack == null || !stack.hasEffect() || dev.sui.render.GlintDistance.skip() || !GL11.glIsEnabled(GL11.GL_DEPTH_TEST)) return;
      LegacyGlint.drawGuiGlint(this.textureManager, RES_ITEM_GLINT, this.zLevel, x, y);
    } catch (Throwable ignored) { }
  }
}
