package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.LoadingScreenRenderer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Hides the loading screen, which would draw over the window in the middle of a seek.
 */
@Mixin(LoadingScreenRenderer.class)
public abstract class LoadingScreenMixin {
  @WrapMethod(method = {"resetProgressAndMessage", "displaySavingString", "m_03194980", "displayLoadingString"})
  private void play$message(String message, Operation<Void> original) {
    if (!ReplayState.active) original.call(message);
  }

  @WrapMethod(method = "setLoadingProgress")
  private void play$progress(int progress, Operation<Void> original) {
    if (!ReplayState.active) original.call(progress);
  }
}
