package dev.envoy.mixins;

import io.netty.channel.Channel;
import net.minecraft.network.NetworkManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetworkManager.class)
public interface RelayNetworkManagerAccessor {
    @Accessor("channel")
    Channel relay$getChannel();
}
