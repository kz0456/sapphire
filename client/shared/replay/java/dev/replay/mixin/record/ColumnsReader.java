package dev.replay.mixin.record;

import java.util.List;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkProviderClient.class)
public interface ColumnsReader {
  @Accessor("chunkListing")
  List<Chunk> record$chunks();
}
