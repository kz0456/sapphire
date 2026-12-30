package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.labels.LabelsModule;
import dev.sui.social.RankIcon;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shows the player's own label, leaves F1 to the card's toggles and sends sneaking labels through the restyled routine.
 *
 * <p>The priority is above the default, so that Envoy's own cancel at the start of the name method runs first.
 */
@Mixin(value = RendererLivingEntity.class, priority = 1100)
public abstract class LabelsRendererLivingEntityMixin {
  @Shadow
  protected abstract boolean canRenderName(EntityLivingBase entity);

  /**
   * Lowers the anchor, which 1.8.9 does before the billboard rotates.
   */
  @ModifyArg(method = "renderName(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V", ordinal = 0), index = 1)
  private float sui$sneakWorldY(float y) {
    return y + LabelsModule.SNEAK_Y;
  }

  @ModifyArg(method = "renderName(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V", ordinal = 1), index = 1)
  private float sui$removeSneakBillboardDrop(float y) {
    return 0f;
  }

  // with Nametags off, vanilla draws a sneaking player's name in this method instead of the label routine
  // make room for the Sapphire mark and draw it as strong as the name, which is dimmed less
  @WrapOperation(method = "renderName(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;getStringWidth(Ljava/lang/String;)I"))
  private int sui$sneakWidth(FontRenderer font, String text, Operation<Integer> original, EntityLivingBase entity) {
    int width = original.call(font, text);
    return LabelsModule.hasBadge(entity, text) ? width + LabelsModule.BADGE_SPACE : width;
  }

  @WrapOperation(method = "renderName(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I"))
  private int sui$sneakBadge(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original,
      EntityLivingBase entity) {
    Entity owner = LabelsModule.badgeOwner(entity, text);
    color = LabelsModule.sneakColour(color | 0xFF000000);
    if (owner == null) return original.call(font, text, x, y, color);
    x += LabelsModule.BADGE_SPACE;
    int result = original.call(font, text, x, y, color);
    RankIcon.drawSneaking(owner, x, y, (color >>> 24) / 255f);
    return result;
  }

  @Inject(method = "canRenderName(Lnet/minecraft/entity/EntityLivingBase;)Z", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$labelsOwnName(EntityLivingBase entity, CallbackInfoReturnable<Boolean> cir) {
    LabelsModule labels = LabelsModule.active();
    if (labels == null) return;
    try {
      int answer = labels.ownLabel(entity);
      if (answer >= 0) cir.setReturnValue(answer == 1);
    } catch (Throwable error) {
      Sui.reportOnce("nametag own name", error);
    }
  }

  @ModifyExpressionValue(method = "canRenderName(Lnet/minecraft/entity/EntityLivingBase;)Z",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;isGuiEnabled()Z"), require = 0)
  private boolean sui$labelsHudHidden(boolean vanilla) {
    // the card decides per group (players, armor stands, others) when the label is drawn
    return vanilla || LabelsModule.active() != null;
  }

  @Inject(method = "renderName(Lnet/minecraft/entity/EntityLivingBase;DDD)V", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$labelsSneaking(EntityLivingBase entity, double x, double y, double z, CallbackInfo ci) {
    LabelsModule labels = LabelsModule.active();
    if (labels == null) return;
    try {
      if (!labels.takesSneakLabel(entity)) return;
      ci.cancel();
      if (canRenderName(entity)) labels.drawSneakLabel((Render<?>) (Object) this, entity, x, y, z);
    } catch (Throwable error) {
      Sui.reportOnce("nametag sneaking", error);
    }
  }
}
