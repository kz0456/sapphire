package dev.replay.mixin.record;

import dev.replay.record.RecordHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Records a waiting packet where it is applied, including the ones HitFix applies between two ticks.
 */
@Mixin(NetworkManager.class)
public abstract class PacketMixin {
  @WrapOperation(method = "processReceivedPackets", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/network/Packet;processPacket(Lnet/minecraft/network/INetHandler;)V"))
  private void record$apply(Packet packet, INetHandler handler, Operation<Void> original) {
    if (!(handler instanceof NetHandlerPlayClient)) {
      original.call(packet, handler);
      return;
    }
    RecordHooks.applying(packet);
    original.call(packet, handler);
    RecordHooks.applied();
  }
}
