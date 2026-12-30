package dev.hcfopt;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/**
 * Reads both light channels for a rendered entity or particle from the same chunk.
 */
public final class EntityLight {
    private EntityLight() {}

    /**
     * Entity.getBrightnessForRender has already checked blockExists(x, 0, z)
     * in the ordinary client world both light queries would look up the same block and chunk again
     * neighbor light, world edges and custom worlds are left to vanilla
     */
    public static int packed(World world, int x, int y, int z, int minimum) {
        if (world.getClass() == WorldClient.class && y >= 0 && y < 256
                && x >= -30000000 && x < 30000000 && z >= -30000000 && z < 30000000) {
            Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
            int lx = x & 15, lz = z & 15;
            if (!chunk.getBlock(lx, y, lz).getUseNeighborBrightness()) {
                int sky = world.provider.hasNoSky ? 0 : chunk.getSavedLightValue(EnumSkyBlock.Sky, lx, y, lz);
                int block = chunk.getSavedLightValue(EnumSkyBlock.Block, lx, y, lz);
                return (sky << 20) | (Math.max(block, minimum) << 4);
            }
        }
        return world.getLightBrightnessForSkyBlocks(x, y, z, minimum);
    }
}
