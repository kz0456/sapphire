package dev.sui.mixin;

import dev.sui.feature.nickhider.NickHiderModule;
import net.minecraft.client.gui.FontRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Replaces the player's name for Nick Hider.
 *
 * <p>Every text drawn by the game's font goes through {@code renderStringAtPos}, and {@code getStringWidth} measures it.
 * The name is replaced in both, so that layouts which measure first keep the right width, such as the tab list,
 * nametags and scoreboard.
 */
@Mixin(FontRenderer.class)
public abstract class NickHiderFontRendererMixin {
  @ModifyVariable(method = "renderStringAtPos", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
  private String sui$nickDrawn(String text) {
    return NickHiderModule.replace(text);
  }

  @ModifyVariable(method = "getStringWidth", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
  private String sui$nickMeasured(String text) {
    return NickHiderModule.replace(text);
  }
}
