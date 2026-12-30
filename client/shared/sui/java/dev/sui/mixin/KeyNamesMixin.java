package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sapphire.text.T;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Translates the names of keys.
 *
 * <p>The game shows their English code names, such as LSHIFT, in every language.
 */
@Mixin(GameSettings.class)
public abstract class KeyNamesMixin {
  @ModifyReturnValue(method = "getKeyDisplayString", at = @At("RETURN"), require = 0)
  private static String sui$keyName(String name) {
    // a letter is always itself, as N is also a direction
    return name == null || name.length() < 2 ? name : T.in("key", name);
  }
}
