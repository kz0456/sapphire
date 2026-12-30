package dev.replay.mixin.host;

import dev.sapphire.replay.ReplayState;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Applies the vignette at once in a replay.
 *
 * <p>It normally fades by a hundredth per drawn frame, which would make the same moment look different.
 */
@Mixin(GuiIngame.class)
public abstract class VignetteMixin {
  @ModifyConstant(method = "renderVignette", constant = @Constant(doubleValue = 0.01))
  private double replay$atOnce(double step) {
    return ReplayState.active ? 1 : step;
  }
}
