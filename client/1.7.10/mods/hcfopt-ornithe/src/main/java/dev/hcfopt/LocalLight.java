package dev.hcfopt;

import net.minecraft.block.Block;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;

/**
 * Evaluates the light of one position from its current client chunk.
 *
 * <p>Only looks up neighbors that cross a chunk border.
 */
public final class LocalLight {
    private LocalLight() {}

    /**
     * Returns the light value, or a negative one when the caller has to use World.computeLightValue.
     */
    public static int compute(World world, int x, int y, int z, EnumSkyBlock type) {
        if (y <= 0 || y >= 255 || x < -30000000 || x >= 30000000 || z < -30000000 || z >= 30000000
                || world.getClass() != WorldClient.class
                || world.getChunkProvider().getClass() != ChunkProviderClient.class) return -1;
        Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
        boolean missing = chunk.getClass() == EmptyChunk.class;
        if (!missing && chunk.getClass() != Chunk.class) return -1;
        int lx = x & 15, lz = z & 15;
        if (type == EnumSkyBlock.Sky && chunk.canBlockSeeTheSky(lx, y, lz)) return 15;
        Block block = chunk.getBlock(lx, y, lz);
        int light = type == EnumSkyBlock.Sky ? 0 : block.getLightValue();
        int opacity = Math.max(1, block.getLightOpacity());
        if (opacity >= 15) {
            if (block.getLightValue() <= 0) return 0;
            opacity = 1;
        }
        if (light >= 14) return light;
        // a missing chunk reads zero, but a loaded neighbor can still light the boundary during the flood fill
        // a corner touches two other chunks, so both are checked
        int adjacent = missing ? 0 : Math.max(chunk.getSavedLightValue(type, lx, y - 1, lz),
                                               chunk.getSavedLightValue(type, lx, y + 1, lz));
        if (lz == 0) adjacent = Math.max(adjacent, world.getSavedLightValue(type, x, y, z - 1));
        else if (!missing) adjacent = Math.max(adjacent, chunk.getSavedLightValue(type, lx, y, lz - 1));
        if (lz == 15) adjacent = Math.max(adjacent, world.getSavedLightValue(type, x, y, z + 1));
        else if (!missing) adjacent = Math.max(adjacent, chunk.getSavedLightValue(type, lx, y, lz + 1));
        if (lx == 0) adjacent = Math.max(adjacent, world.getSavedLightValue(type, x - 1, y, z));
        else if (!missing) adjacent = Math.max(adjacent, chunk.getSavedLightValue(type, lx - 1, y, lz));
        if (lx == 15) adjacent = Math.max(adjacent, world.getSavedLightValue(type, x + 1, y, z));
        else if (!missing) adjacent = Math.max(adjacent, chunk.getSavedLightValue(type, lx + 1, y, lz));
        return Math.max(light, adjacent - opacity);
    }
}
