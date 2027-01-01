package dev.sui.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.Sui;
import dev.sui.feature.audio.AudioDevices;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.PrintWriter;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the chosen audio device in options.txt, where newer versions of the game keep theirs.
 */
@Mixin(GameSettings.class)
public abstract class AudioDeviceOptionsMixin {
  private static final String KEY = "soundDevice:";

  @Shadow private File optionsFile;

  @Inject(method = "loadOptions", at = @At("RETURN"))
  private void sui$loadDevice(CallbackInfo ci) {
    if (!optionsFile.isFile()) return;
    try (BufferedReader reader = new BufferedReader(new FileReader(optionsFile))) {
      for (String line; (line = reader.readLine()) != null; ) {
        if (!line.startsWith(KEY)) continue;
        String device = line.substring(KEY.length());
        AudioDevices.choose("\"\"".equals(device) ? "" : device);
      }
    } catch (Exception error) {
      Sui.reportOnce("audio device setting", error);
    }
  }

  @Inject(method = "saveOptions", at = @At(value = "INVOKE", target = "Ljava/io/PrintWriter;close()V"))
  private void sui$saveDevice(CallbackInfo ci, @Local PrintWriter writer) {
    String device = AudioDevices.chosen();
    writer.println(KEY + (device.isEmpty() ? "\"\"" : device));
  }
}
