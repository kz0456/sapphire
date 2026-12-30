package yt.ren.astatine.terrain;

import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.World;
import net.minecraft.world.WorldRegion;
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

    public static WorldChunk saved(LongFunction<WorldChunk> cache, int x, int z) {
        return cache == null ? null : cache.apply(x & 0xffffffffL | (long) z << 32);
    }

    private static final Function<Supplier<?>, ?> REGION = findRegion();

    @SuppressWarnings("unchecked")
    private static Function<Supplier<?>, ?> findRegion() {
        return (Function<Supplier<?>, ?>) FabricLoader.getInstance().getObjectShare().get("sui:terrainRegion");
    }

    public static WorldRegion region(World world, int x, int y, int z) {
        if (REGION == null) return createRegion(world, x, y, z);
        return (WorldRegion) REGION.apply(() -> createRegion(world, x, y, z));
    }

    private static WorldRegion createRegion(World world, int x, int y, int z) {
        return new WorldRegion(world, x - 1, y - 1, z - 1, x + 17, y + 17, z + 17, 1);
    }
}
