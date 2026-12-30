package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import dev.sui.feature.leveldigits.LevelDigitsModule;
import net.minecraft.item.ItemPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Shows the strength of a potion ("potion.potency.N") as digits for Level digits.
 *
 * <p>Every other lookup in the tooltip, such as effect names and attributes, is recognized by its key and not changed.
 */
@Mixin(ItemPotion.class)
public abstract class LevelDigitsItemPotionMixin {
  @WrapOperation(method = "addInformation",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StatCollector;translateToLocal(Ljava/lang/String;)Ljava/lang/String;"),
      require = 0)
  private String sui$potionDigits(String key, Operation<String> original) {
    String digits = null;
    try {
      LevelDigitsModule module = LevelDigitsModule.active();
      if (module != null) digits = module.potionStrength(key);
    } catch (Throwable error) {
      Sui.reportOnce("numerical enchantments potion", error);
    }
    return digits != null ? digits : original.call(key);
  }
}
