package dev.sui.mixin;

import dev.sapphire.text.T;
import net.minecraft.client.resources.Locale;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Translates names the game has no key for, which are our key bindings and their headings in Controls.
 */
@Mixin(Locale.class)
public abstract class LocaleMixin {
  @Inject(method = "translateKeyPrivate", at = @At("RETURN"), cancellable = true, require = 0)
  private void sui$ownWords(String key, CallbackInfoReturnable<String> cir) {
    if (cir.getReturnValue() != key) return;
    String word = T.t(key);
    if (word != key) cir.setReturnValue(word);
  }
}
