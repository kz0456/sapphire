package dev.sui.mixin;

import dev.sapphire.text.T;
import net.minecraft.client.gui.GuiOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Translates the only button of Options whose text is not in the game's language files.
 */
@Mixin(GuiOptions.class)
public abstract class SecretSettingsMixin {
  @ModifyConstant(method = "initGui", constant = @Constant(stringValue = "Super Secret Settings..."), require = 0)
  private String sui$words(String english) {
    return T.t(english);
  }
}
