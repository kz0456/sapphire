package dev.sui.mixin;

import dev.sui.feature.centerinventory.CenterInventoryModule;
import dev.sui.hud.module.PotionModule;
import dev.sui.sapphire.Gfx;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.InventoryEffectRenderer;
import net.minecraft.inventory.Container;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryEffectRenderer.class)
public abstract class CenterInventoryMixin extends GuiContainer {
  @Shadow private boolean hasActivePotionEffects;

  protected CenterInventoryMixin(Container container) { super(container); }

  // 1.8.9 recalculates guiLeft each tick, and slots can be tested for the mouse before the next draw
  @Inject(method = Gfx.INVENTORY_EFFECT_LAYOUT, at = @At("RETURN"), require = 1)
  private void sui$afterEffectLayout(CallbackInfo ci) {
    sui$updateInventoryPosition();
  }

  @Inject(method = "drawScreen", at = @At("HEAD"), require = 1)
  private void sui$refreshInventoryPosition(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
    sui$updateInventoryPosition();
  }

  @Unique private void sui$updateInventoryPosition() {
    if (mc.thePlayer == null) return;
    hasActivePotionEffects = PotionModule.showInventoryEffects() && !mc.thePlayer.getActivePotionEffects().isEmpty();
    int space = width - xSize;
    // vanilla divides after subtracting 200, which changes the borders of the slots on narrow screens with an odd width
    guiLeft = hasActivePotionEffects && !CenterInventoryModule.on() ? 160 + (space - 200) / 2 : space / 2;
  }
}
