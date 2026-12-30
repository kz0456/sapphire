package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.leveldigits.LevelDigitsModule;
import net.minecraft.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shows the level of an enchantment as digits for Level digits. The name is not changed.
 */
@Mixin(Enchantment.class)
public abstract class LevelDigitsEnchantmentMixin {
  @WrapOperation(method = "getTranslatedName",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StatCollector;translateToLocal(Ljava/lang/String;)Ljava/lang/String;"),
      require = 0)
  private String sui$levelDigits(String key, Operation<String> original) {
    String digits = null;
    try {
      LevelDigitsModule module = LevelDigitsModule.active();
      if (module != null) digits = module.enchantmentLevel(key);
    } catch (Throwable error) {
      Sui.reportOnce("numerical enchantments level", error);
    }
    return digits != null ? digits : original.call(key);
  }
}
