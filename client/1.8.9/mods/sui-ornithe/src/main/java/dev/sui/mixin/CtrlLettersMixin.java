package dev.sui.mixin;

import dev.sui.input.Letters;
import net.minecraft.client.gui.GuiScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Makes Ctrl+A, C, V and X in text fields go by the letter on the key.
 *
 * <p>The game goes by its place on an American keyboard.
 */
@Mixin(GuiScreen.class)
public abstract class CtrlLettersMixin {
  @ModifyVariable(method = {"isKeyComboCtrlA", "isKeyComboCtrlC", "isKeyComboCtrlV", "isKeyComboCtrlX"}, at = @At("HEAD"), argsOnly = true, require = 0)
  private static int sui$letter(int key) {
    return GuiScreen.isCtrlKeyDown() ? Letters.of(key) : key;
  }
}
