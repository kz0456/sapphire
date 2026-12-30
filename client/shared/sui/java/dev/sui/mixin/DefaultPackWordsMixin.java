package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sapphire.text.T;
import net.minecraft.client.resources.ResourcePackListEntryDefault;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Translates the name and description of the game's own resource pack, which are English in every language.
 */
@Mixin(ResourcePackListEntryDefault.class)
public abstract class DefaultPackWordsMixin {
  @ModifyReturnValue(method = "m_03187012", at = @At("RETURN"), require = 0)
  private String sui$name(String name) {
    return T.in("pack", name);
  }

  @ModifyReturnValue(method = "m_71422486", at = @At("RETURN"), require = 0)
  private String sui$description(String text) {
    String word = text.replace("\u00a7r", "");
    String own = T.t(word);
    return own.equals(word) ? text : own;
  }
}
