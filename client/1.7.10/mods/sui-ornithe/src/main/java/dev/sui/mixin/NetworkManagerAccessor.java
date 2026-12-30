package dev.sui.mixin;

import java.util.Queue;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetworkManager.class)
public interface NetworkManagerAccessor {
  /**
   * Returns the packets that the network thread left for the game thread.
   */
  @Accessor("receivedPacketsQueue") Queue<?> sui$receivedPackets();
}
