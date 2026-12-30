package dev.envoy.mixins;

import dev.envoy.relay.RelayRules;
import net.minecraft.network.play.client.C01PacketChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(C01PacketChatMessage.class)
public abstract class MixinRelayChatPacket {
    @ModifyConstant(method = "<init>(Ljava/lang/String;)V", constant = @Constant(intValue = 100), require = 2)
    private int envoy$applyChatPacketLength(int original) {
        return RelayRules.chatLength(original);
    }
}
