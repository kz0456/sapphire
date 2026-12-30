package dev.sui.mixin;

import dev.sui.Sui;
import dev.sui.feature.hotbarwheel.HotbarWheelModule;
import net.minecraft.entity.player.InventoryPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the Hotbar wheel module choose the slot for a wheel event, which skips the step of vanilla.
 */
@Mixin(InventoryPlayer.class)
public abstract class HotbarWheelInventoryPlayerMixin {
  @Shadow public int currentItem;

  @Inject(method = "changeCurrentItem", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hotbarWheel(int delta, CallbackInfo ci) {
    try {
      HotbarWheelModule module = HotbarWheelModule.active();
      if (module == null || !module.replacesVanilla()) return;
      currentItem = module.slotAfter(currentItem, delta);
      ci.cancel();
    } catch (Throwable error) {
      Sui.reportOnce("scroll tweaks wheel", error);
    }
  }
}
