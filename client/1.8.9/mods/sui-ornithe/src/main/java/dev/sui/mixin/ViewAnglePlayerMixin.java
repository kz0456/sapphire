package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.sui.Sui;
import dev.sui.feature.viewangle.ViewAngleModule;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Takes the player's FOV multiplier (speed, sprint, flight, bow) from the FOV Changer.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class ViewAnglePlayerMixin {
  @ModifyReturnValue(method = "getFovModifier", at = @At("RETURN"), require = 0)
  private float sui$viewAngleMultiplier(float vanilla) {
    ViewAngleModule module = ViewAngleModule.active();
    if (module == null) return vanilla;
    try {
      return module.playerMultiplier((EntityPlayer) (Object) this, vanilla);
    } catch (Throwable error) {
      Sui.reportOnce("FOV changer multiplier", error);
      return vanilla;
    }
  }
}
