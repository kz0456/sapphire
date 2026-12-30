package dev.sui.mixin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes the Twitch broadcast keys from Controls and unbinds them, so that F6 does nothing.
 *
 * <p>This happens after the options file is read, so that a saved key does not return.
 */
@Mixin(GameSettings.class)
public abstract class NoBroadcastKeysMixin {
  @Inject(method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V", at = @At("RETURN"), require = 0)
  private void sui$dropBroadcastKeys(CallbackInfo ci) {
    GameSettings settings = (GameSettings) (Object) this;
    List<KeyBinding> gone = Arrays.asList(settings.keyBindStreamStartStop, settings.keyBindStreamPauseUnpause,
        settings.keyBindStreamCommercials, settings.keyBindStreamToggleMic);
    List<KeyBinding> kept = new ArrayList<KeyBinding>();

    for (KeyBinding key : settings.keyBindings)
      if (!gone.contains(key)) kept.add(key);
    for (KeyBinding key : gone)
      if (key != null) key.setKeyCode(0);
    settings.keyBindings = kept.toArray(new KeyBinding[0]);
    KeyBinding.resetKeyBindingArrayAndHash();
  }
}
