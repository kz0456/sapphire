package dev.sui.mixin;

import dev.sui.config.GlobalOptions;
import net.minecraft.client.gui.FontRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Removes every drop shadow drawn with the vanilla font.
 *
 * <p>drawStringWithShadow ends up here with dropShadow set.
 */
@Mixin(FontRenderer.class)
public abstract class FontRendererMixin {
  @ModifyVariable(method = "drawString(Ljava/lang/String;FFIZ)I", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
  private boolean sui$noShadow(boolean dropShadow) {
    return dropShadow && GlobalOptions.textShadow;
  }
}
