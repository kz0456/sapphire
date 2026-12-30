package dev.replay.mixin.play;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.replay.play.PlayHooks;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Keeps the settings of a replay out of options.txt.
 */
@Mixin(value = GameSettings.class, priority = 2000)
public abstract class GameSettingsMixin {
  @WrapMethod(method = "saveOptions")
  private void play$save(Operation<Void> original) {
    if (!PlayHooks.holdOptions()) original.call();
  }
}
