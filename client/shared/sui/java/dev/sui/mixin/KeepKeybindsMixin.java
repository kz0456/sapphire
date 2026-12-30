package dev.sui.mixin;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the saved keys of mods that are not registered yet.
 *
 * <p>Mods register their keys at different times after the game starts, and saving the options only writes those
 * registered so far.
 */
@Mixin(GameSettings.class)
public abstract class KeepKeybindsMixin {
  @Shadow private File optionsFile;
  @Shadow public KeyBinding[] keyBindings;
  @Unique private List<String> sui$notRegistered;

  @Inject(method = "saveOptions", at = @At("HEAD"), require = 0)
  private void sui$rememberNotRegistered(CallbackInfo ci) {
    sui$notRegistered = new ArrayList<String>();
    try {
      if (!optionsFile.isFile()) return;
      Set<String> known = new HashSet<String>();
      for (KeyBinding key : keyBindings) known.add(key.getKeyDescription());
      for (String line : Files.readAllLines(optionsFile.toPath(), StandardCharsets.UTF_8)) {
        int colon = line.lastIndexOf(':');
        if (!line.startsWith("key_") || colon <= 4) continue;
        String description = line.substring(4, colon), renamed = dev.sui.config.CardRenames.newKey(description);
        // the line of a renamed key goes away once the key is registered, and therefore saved, under its new name
        if (!known.contains(description) && (renamed == null || !known.contains(renamed))) sui$notRegistered.add(line);
      }
    } catch (Throwable ignored) {
      sui$notRegistered.clear();
    }
  }

  @Inject(method = "saveOptions", at = @At("RETURN"), require = 0)
  private void sui$keepNotRegistered(CallbackInfo ci) {
    try {
      if (sui$notRegistered != null && !sui$notRegistered.isEmpty()) {
        Files.write(optionsFile.toPath(), sui$notRegistered, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
      }
    } catch (Throwable ignored) {
      // the keys are written again by the next save
    }
  }
}
