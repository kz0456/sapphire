package dev.replay.mixin.play;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(NetHandlerPlayClient.class)
public interface NetHandlerAccessor {
  @Accessor("playerInfoMap")
  Map<UUID, NetworkPlayerInfo> play$playerInfoMap();

  @Accessor("avRandomizer")
  Random play$random();
}
