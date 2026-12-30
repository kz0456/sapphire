package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.render.NameText;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Takes the text of name tags from {@link NameText}, which does not format a new copy every frame.
 */
@Mixin(RendererLivingEntity.class)
public abstract class NameTextMixin {
  @WrapOperation(method = "passSpecialRender(Lnet/minecraft/entity/EntityLivingBase;DDD)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/IChatComponent;getFormattedText()Ljava/lang/String;"), require = 0)
  private String sui$nameText(IChatComponent component, Operation<String> original) {
    try {
      return NameText.formatted(component);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("name tag text", error);
      return original.call(component);
    }
  }
}
