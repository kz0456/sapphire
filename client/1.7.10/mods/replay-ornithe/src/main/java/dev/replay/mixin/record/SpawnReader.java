package dev.replay.mixin.record;

import net.minecraft.entity.EntityTrackerEntry;
import net.minecraft.network.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityTrackerEntry.class)
public interface SpawnReader {
  @Invoker("m_34009689")
  Packet record$spawnPacket();
}
