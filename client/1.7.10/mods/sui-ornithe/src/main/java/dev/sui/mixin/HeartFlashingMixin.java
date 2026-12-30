package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.config.GlobalOptions;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Keeps the hearts solid with heart flashing off.
 *
 * <p>1.7.10 blinks them while {@code hurtResistantTime / 3 % 2 == 1}, its first read in renderIcons, which is answered
 * with 0. The game jar has no local variable table, so the 1.8.9 hook on the blink flag cannot be used.
 */
@Mixin(GuiIngame.class)
public abstract class HeartFlashingMixin {
  @ModifyExpressionValue(method = "renderIcons", at = @At(value = "FIELD",
      target = "Lnet/minecraft/client/entity/EntityClientPlayerMP;hurtResistantTime:I", ordinal = 0), require = 0)
  private int sui$heartFlashing(int hurtResistantTime) {
    return GlobalOptions.heartFlashing == 0 ? 0 : hurtResistantTime;
  }
}
