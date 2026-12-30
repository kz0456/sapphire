package dev.sui.terrain;

import dev.sui.config.GlobalOptions;
import java.util.function.Function;
import java.util.function.LongFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import java.util.function.Supplier;
import net.minecraft.tileentity.TileEntity;

/**
 * Keeps the terrain data of a column readable after the server has unloaded it.
 */
public final class TerrainPreload {
  public interface Provider extends LongFunction<Chunk> {
    Chunk sui$cachedChunk(long key);

    @Override
    default Chunk apply(long key) { return sui$cachedChunk(key); }
    void sui$clearCachedChunks();
  }

  private TerrainPreload() {}

  public static void register() {
    FabricLoader.getInstance().getObjectShare().put("sui:terrainCache",
        (Function<Object, LongFunction<Chunk>>) TerrainPreload::lookup);
    FabricLoader.getInstance().getObjectShare().put("sui:terrainRegion",
        (Function<Supplier<?>, Object>) TerrainPreload::region);
  }

  public static Chunk chunkForRender(World world, int x, int z) {
    Chunk live = world.getChunkFromChunkCoords(x, z);
    if (!live.isEmpty() || GlobalOptions.preloadedChunks == 0) return live;
    Provider provider = provider(world);
    Chunk saved = provider == null ? null : provider.sui$cachedChunk(key(x, z));
    return saved == null ? live : saved;
  }

  public static Provider provider(World world) {
    if (world == null) return null;
    Object provider = world.getChunkProvider();
    return provider instanceof Provider ? (Provider) provider : null;
  }

  public static long key(int x, int z) {
    return x & 0xffffffffL | (long) z << 32;
  }

  private static LongFunction<Chunk> lookup(Object world) {
    if (GlobalOptions.preloadedChunks == 0 || !(world instanceof World)) return null;
    return provider((World) world);
  }

  private static final ThreadLocal<Boolean> IN_REGION = new ThreadLocal<>();

  public static Object region(Supplier<?> build) {
    if (GlobalOptions.preloadedChunks == 0 || usesRegion()) return build.get();
    IN_REGION.set(Boolean.TRUE);
    try {
      return build.get();
    } finally {
      IN_REGION.remove();
    }
  }

  public static boolean usesRegion() {
    return GlobalOptions.preloadedChunks > 0 && IN_REGION.get() == Boolean.TRUE;
  }

  public static Chunk copy(World world, Chunk source) {
    return new CachedChunk(world, source);
  }

  private static final class CachedChunk extends Chunk {
    CachedChunk(World world, Chunk source) {
      super(world, source.xPosition, source.zPosition);
      // the provider discards the source column, so its sections can be kept without copying every block
      setStorageArrays(source.getBlockStorageArray().clone());
      setBiomeArray(source.getBiomeArray().clone());
      System.arraycopy(source.heightMap, 0, heightMap, 0, heightMap.length);
      heightMapMinimum = source.heightMapMinimum;
    }

    @Override
    public TileEntity getBlockTileEntityInChunk(int x, int y, int z) { return null; }
  }
}
