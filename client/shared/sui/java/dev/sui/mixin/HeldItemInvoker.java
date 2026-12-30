package dev.sui.mixin;

import net.minecraft.client.multiplayer.PlayerControllerMP;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerControllerMP.class)
public interface HeldItemInvoker {
  /**
   * Tell the server the selected slot, if it changed since the last time.
   */
  @Invoker("syncCurrentPlayItem")
  void sui$sendHeldItem();
}
