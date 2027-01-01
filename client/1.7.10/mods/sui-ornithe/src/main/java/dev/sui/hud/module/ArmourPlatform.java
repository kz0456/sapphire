package dev.sui.hud.module;

import dev.sui.sapphire.Gfx;
import dev.sapphire.compat.Compat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound$AttenuationType;
import net.minecraft.client.audio.PositionedSound;
import dev.sapphire.compat.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

final class ArmourPlatform {
  private ArmourPlatform() {}

  static int maxDamage(ItemStack stack) { return stack.getMaxDurability(); }
  static int damage(ItemStack stack) { return stack.getCurrentDurability(); }

  static void playWarning(Minecraft mc, float level) {
    mc.getSoundHandler().playSound(new WarningSound(level));
  }

  private static final class WarningSound extends PositionedSound {
    private static final ResourceLocation ANVIL_BREAK = new ResourceLocation("random.anvil_break");

    WarningSound(float level) {
      super(ANVIL_BREAK);
      volume = level;
      attenuationType = ISound$AttenuationType.NONE;
    }
  }

  static void drawItem(Minecraft mc, ItemStack stack, int x, int y) {
    GlStateManager.enableRescaleNormal();
    RenderHelper.enableGUIStandardItemLighting();
    try {
      Compat.renderItem(mc, stack, x, y);
      RenderHelper.disableStandardItemLighting();
      Gfx.solidItem(x, y);
    } finally {
      RenderHelper.disableStandardItemLighting();
      GlStateManager.disableRescaleNormal();
      GlStateManager.enableBlend();
    }
  }
}
