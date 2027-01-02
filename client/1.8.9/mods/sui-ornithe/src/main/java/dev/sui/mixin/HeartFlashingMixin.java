package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.sui.config.GlobalOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiIngame;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Changes how hearts blink.
 *
 * <p>The first boolean of renderPlayerStats blinks the hearts and shows the ones just lost. It is kept, cleared, or
 * replaced by the 1.7 blink, which runs while the player cannot be hurt again after a hit and shows no lost hearts.
 */
@Mixin(GuiIngame.class)
public abstract class HeartFlashingMixin {
  @ModifyVariable(method = "renderPlayerStats", at = @At(value = "STORE", ordinal = 0), index = 4, require = 0)
  private boolean sui$heartFlashing(boolean flash) {
    int mode = GlobalOptions.heartFlashing;
    if (mode == 1) return flash;
    if (mode == 0) return false;
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    if (player == null) return flash;
    int timer = player.hurtResistantTime;
    return timer >= 10 && timer / 3 % 2 == 1;
  }

  @ModifyExpressionValue(method = "renderPlayerStats", require = 0,
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/GuiIngame;lastPlayerHealth:I", opcode = Opcodes.GETFIELD))
  private int sui$lostHearts(int health) {
    // 1.7 tries to show them too, but only its server knows the health before the hit
    return GlobalOptions.heartFlashing == 2 ? 0 : health;
  }
}
