package yt.ren.astatine.terrain;

import java.util.function.Function;
import java.util.function.LongFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

public final class TerrainChunks {
    private static final Function<Object, LongFunction<WorldChunk>> CACHE = findCache();

    private TerrainChunks() {}

    @SuppressWarnings("unchecked")
    private static Function<Object, LongFunction<WorldChunk>> findCache() {
        return (Function<Object, LongFunction<WorldChunk>>) FabricLoader.getInstance().getObjectShare().get("sui:terrainCache");
    }

    public static LongFunction<WorldChunk> cache(World world) {
        return CACHE == null ? null : CACHE.apply(world);
    }

    public static WorldChunk get(World world, LongFunction<WorldChunk> cache, int x, int z) {
        WorldChunk live = world.getChunkAt(x, z);
        if (cache == null || !live.isEmpty()) return live;
        WorldChunk saved = cache.apply(x & 0xffffffffL | (long) z << 32);
        return saved == null ? live : saved;
    }
}
