package dev.sui.mixin;

import dev.sui.gui.EffectsBeforeTooltip;
import net.minecraft.client.renderer.InventoryEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Draws potion effects in the inventory below the item tooltip. See {@link EffectsBeforeTooltip}.
 */
@Mixin(InventoryEffectRenderer.class)
public abstract class EffectsBeforeTooltipMixin implements EffectsBeforeTooltip {
  @Shadow private boolean hasActivePotionEffects;
  @Shadow private void drawActivePotionEffects() { }

  @Unique private boolean sui$effectsDrawn;

  @Override
  public void sui$drawEffectsBeforeTooltip() {
    if (!hasActivePotionEffects) return;
    drawActivePotionEffects();
    sui$effectsDrawn = true;
  }

  @Redirect(method = "drawScreen", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/renderer/InventoryEffectRenderer;drawActivePotionEffects()V"), require = 0)
  private void sui$skipIfDrawn(InventoryEffectRenderer self) {
    if (sui$effectsDrawn) {
      sui$effectsDrawn = false;
      return;
    }
    drawActivePotionEffects();
  }
}
