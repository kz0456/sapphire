package dev.hcfopt;

/**
 * Remembers the square of chunks the active chunk list was last built for, so that it is only rebuilt when it would
 * change.
 *
 * <p>The game rebuilds this list every tick around every visible player, which is half a million new objects per second at
 * render distance 12 with forty players. The list is only used for slow background light checks and cave sounds, and
 * the client only has chunks around its own player. One square around the player is enough, which is kept until they
 * enter another chunk. Uses no Minecraft classes, so it can be tested on its own.
 */
public final class ActiveChunkWindow {
    private int centerX, centerZ;
    private int radius = -1;

    /**
     * Returns the chunk of a block coordinate like the game does.
     */
    public static int chunk(double coordinate) {
        return (int) Math.floor(coordinate / 16.0);
    }

    /**
     * Returns a usable radius for a render distance.
     */
    public static int radius(int renderDistanceChunks) {
        return Math.max(0, renderDistanceChunks);
    }

    /**
     * Returns the number of chunks in a square of this radius.
     */
    public static int size(int radius) {
        int side = 2 * radius + 1;
        return side * side;
    }

    /**
     * Whether the list has to be rebuilt.
     *
     * <p>This is the case if nothing was built yet, the player is in another chunk, the render distance changed or
     * something else changed the list.
     */
    public boolean stale(int chunkX, int chunkZ, int newRadius, int listSize) {
        return newRadius != radius || chunkX != centerX || chunkZ != centerZ || listSize != size(newRadius);
    }

    /**
     * Remember the square the list now contains.
     */
    public void rebuilt(int chunkX, int chunkZ, int newRadius) {
        centerX = chunkX;
        centerZ = chunkZ;
        radius = newRadius;
    }
}
