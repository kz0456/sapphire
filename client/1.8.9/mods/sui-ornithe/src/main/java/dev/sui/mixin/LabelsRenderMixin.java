package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import dev.sui.Sui;
import dev.sui.feature.labels.LabelsModule;
import dev.sui.social.RankIcon;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Centers the badge and the name together in both the custom painter and the vanilla renderer.
 */
@Mixin(Render.class)
public abstract class LabelsRenderMixin {
  @Inject(method = "renderLivingLabel", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$labelsRestyle(Entity owner, String text, double x, double y, double z, int maxDistance, CallbackInfo ci) {
    LabelsModule labels = LabelsModule.active();
    if (labels == null) return;
    try {
      if (labels.paint((Render<?>) (Object) this, owner, text, x, y, z, maxDistance)) ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("nametag hook", error);
    }
  }

  @ModifyExpressionValue(method = "renderLivingLabel",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;getStringWidth(Ljava/lang/String;)I", ordinal = 0))
  private int sui$labelWidth(int width, Entity owner, String text, @Share("badge") LocalRef<Entity> badge) {
    badge.set(LabelsModule.badgeOwner(owner, text));
    return badge.get() != null ? width + LabelsModule.BADGE_SPACE : width;
  }

  @WrapOperation(method = "renderLivingLabel",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I"),
      require = 2)
  private int sui$labelPass(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original,
      @Share("badge") LocalRef<Entity> badge) {
    Entity owner = badge.get();
    if (owner == null) return original.call(font, text, x, y, color);
    x += LabelsModule.BADGE_SPACE / 2;
    boolean solid = color == -1;
    if (solid) RankIcon.draw(owner, x, y, true);
    int result = original.call(font, text, x, y, color);
    if (!solid) RankIcon.draw(owner, x, y, false);
    return result;
  }
}
