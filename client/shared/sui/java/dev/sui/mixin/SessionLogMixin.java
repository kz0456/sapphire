package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.report.LogScrub;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Removes the sign-in token from the log.
 *
 * <p>Minecraft logs "(Session ID is token:<access token>:<uuid>)" on every start. The line now says that the session ID is
 * hidden, and everything else passes through {@link LogScrub} unchanged.
 */
@Mixin(Minecraft.class)
public abstract class SessionLogMixin {
  @WrapOperation(method = "<init>", require = 0,
      at = @At(value = "INVOKE", target = "Lorg/apache/logging/log4j/Logger;info(Ljava/lang/String;)V", remap = false))
  private void sui$hideSessionId(Logger logger, String message, Operation<Void> original) {
    String safe = message;
    try {
      safe = LogScrub.clean(message);
    } catch (Throwable ignored) {
      if (message != null && message.startsWith("(Session ID is")) safe = "(Session ID hidden by Sapphire)";
    }
    original.call(logger, safe);
  }
}
