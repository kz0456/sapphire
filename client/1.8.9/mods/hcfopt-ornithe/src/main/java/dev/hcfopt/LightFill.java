package dev.hcfopt;

import java.util.Arrays;
import net.minecraft.block.Block;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;

/**
 * Works out one light update like World.checkLightFor, but can stop after any block and go on in a later frame.
 *
 * <p>New values are only written to the world once the whole update is known, so a paused update never shows the dark step
 * between taking the old light away and spreading the new one.
 */
final class LightFill {
    private static final int REACH = 17, SIZE = 64, HALF = SIZE / 2, UNREAD = -1;
    private static final EnumFacing[] SIDES = EnumFacing.values();
    private static final int IDLE = 0, DARKEN = 1, SPREAD = 2, WRITE = 3;

    private final int[] list = new int[32768];

    /**
     * The current values around the start, 64 blocks each way, and the ones the world had.
     */
    private final byte[] now = new byte[SIZE * SIZE * SIZE], was = new byte[SIZE * SIZE * SIZE];
    private int[] read = new int[4096];
    private int readCount;
    private final Chunk[] chunks = new Chunk[16];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int chunkX, chunkZ;

    private World world;
    private EnumSkyBlock type;
    private int x, y, z, at, count, phase;
    private boolean disturbed;

    LightFill() {
        Arrays.fill(now, (byte) UNREAD);
    }

    boolean active() {
        return phase != IDLE;
    }

    /**
     * Begins an update.
     *
     * @return False when there is nothing to do, as the game leaves light alone next to missing chunks.
     */
    boolean begin(World world, EnumSkyBlock type, int x, int y, int z) {
        if (!world.isAreaLoaded(pos.set(x, y, z), REACH, false)) return false;
        this.world = world;
        this.type = type;
        this.x = x;
        this.y = y;
        this.z = z;
        at = count = 0;
        disturbed = false;
        findChunks();
        int saved = light(HALF, y, HALF), wanted = wanted(HALF, y, HALF);
        phase = SPREAD;
        if (wanted > saved) list[count++] = pack(HALF, y, HALF);
        else if (wanted < saved) {
            list[count++] = pack(HALF, y, HALF) | saved << 18;
            phase = DARKEN;
        }
        return true;
    }

    /**
     * Continues the update until it is done or the time has passed.
     *
     * <p>The world may have changed since the last call.
     *
     * @return Whether the update is done.
     */
    boolean step(long deadline) {
        findChunks();
        int n = 0;
        while (true) {
            if (at == count) {
                if (phase == WRITE) {
                    forget();
                    return true;
                }
                if (phase == SPREAD) count = readCount;
                phase++;
                at = 0;
                continue;
            }
            if ((++n & 31) == 0 && System.nanoTime() - deadline >= 0) return false;
            if (phase == DARKEN) darken(list[at++]);
            else if (phase == SPREAD) spread(list[at++]);
            else write(read[at++]);
        }
    }

    /**
     * Whether the world's own light changed under a paused update, which makes it worth doing once more.
     */
    boolean disturbed() {
        return disturbed;
    }

    void forget() {
        for (int i = 0; i < readCount; i++) now[read[i]] = UNREAD;
        readCount = 0;
        phase = IDLE;
        world = null;
        Arrays.fill(chunks, null);
    }

    private void darken(int entry) {
        int px = entry & 63, py = (entry >> 6 & 63) - HALF + y, pz = entry >> 12 & 63, level = entry >> 18 & 15;
        if (light(px, py, pz) != level) return;
        light(px, py, pz, 0);
        if (level <= 0 || distance(px, py, pz) >= REACH) return;
        for (EnumFacing side : SIDES) {
            int nx = px + side.getFrontOffsetX(), ny = py + side.getFrontOffsetY(), nz = pz + side.getFrontOffsetZ();
            int left = level - Math.max(1, block(nx, ny, nz).getLightOpacity());
            if (light(nx, ny, nz) == left && count < list.length) list[count++] = pack(nx, ny, nz) | left << 18;
        }
    }

    private void spread(int entry) {
        int px = entry & 63, py = (entry >> 6 & 63) - HALF + y, pz = entry >> 12 & 63;
        int saved = light(px, py, pz), wanted = wanted(px, py, pz);
        if (wanted == saved) return;
        light(px, py, pz, wanted);
        if (wanted < saved || distance(px, py, pz) >= REACH || count >= list.length - 6) return;
        if (light(px - 1, py, pz) < wanted) list[count++] = pack(px - 1, py, pz);
        if (light(px + 1, py, pz) < wanted) list[count++] = pack(px + 1, py, pz);
        if (light(px, py - 1, pz) < wanted) list[count++] = pack(px, py - 1, pz);
        if (light(px, py + 1, pz) < wanted) list[count++] = pack(px, py + 1, pz);
        if (light(px, py, pz - 1) < wanted) list[count++] = pack(px, py, pz - 1);
        if (light(px, py, pz + 1) < wanted) list[count++] = pack(px, py, pz + 1);
    }

    private void write(int cell) {
        if (now[cell] == was[cell]) return;
        int px = cell & 63, py = (cell >> 6 & 63) - HALF + y, pz = cell >> 12;
        // the listeners may keep it
        BlockPos at = new BlockPos(x + px - HALF, py, z + pz - HALF);
        if (chunk(px, pz).getLightFor(type, at) != was[cell]) disturbed = true;
        world.setLightFor(type, at, now[cell]);
    }

    /**
     * Returns World.getRawLight over the values kept here.
     */
    private int wanted(int px, int py, int pz) {
        Chunk chunk = chunk(px, pz);
        if (type == EnumSkyBlock.SKY && chunk.canSeeSky(pos.set(x + px - HALF, py, z + pz - HALF))) return 15;
        Block block = block(px, py, pz);
        int light = type == EnumSkyBlock.SKY ? 0 : block.getLightValue();
        int opacity = block.getLightOpacity();
        if (opacity >= 15 && block.getLightValue() > 0) opacity = 1;
        if (opacity < 1) opacity = 1;
        if (opacity >= 15) return 0;
        if (light >= 14) return light;
        for (EnumFacing side : SIDES) {
            int from = light(px + side.getFrontOffsetX(), py + side.getFrontOffsetY(), pz + side.getFrontOffsetZ()) - opacity;
            if (from > light) light = from;
            if (light >= 14) return light;
        }
        return light;
    }

    private Block block(int px, int py, int pz) {
        return py < 0 || py > 255 ? net.minecraft.init.Blocks.air : chunk(px, pz).getBlockState(pos.set(x + px - HALF, py, z + pz - HALF)).getBlock();
    }

    private int light(int px, int py, int pz) {
        if (py > 255) return type.defaultLightValue;
        if (py < 0) py = 0;
        int cell = pack(px, py, pz);
        int value = now[cell];
        if (value != UNREAD) return value;
        value = chunk(px, pz).getLightFor(type, pos.set(x + px - HALF, py, z + pz - HALF));
        if (readCount == read.length) read = Arrays.copyOf(read, readCount * 2);
        read[readCount++] = cell;
        return now[cell] = was[cell] = (byte) value;
    }

    /**
     * Stores a light value.
     *
     * <p>Values the world would not keep (outside its height, or in a missing chunk) are ignored.
     */
    private void light(int px, int py, int pz, int value) {
        if (py < 0 || py > 255 || chunk(px, pz) instanceof EmptyChunk) return;
        light(px, py, pz);
        now[pack(px, py, pz)] = (byte) value;
    }

    private int pack(int px, int py, int pz) {
        return px | py - y + HALF << 6 | pz << 12;
    }

    private int distance(int px, int py, int pz) {
        return Math.abs(px - HALF) + Math.abs(py - y) + Math.abs(pz - HALF);
    }

    /**
     * Finds the chunks an update can touch, which are at most 4 by 4.
     */
    private void findChunks() {
        chunkX = x - REACH - 1 >> 4;
        chunkZ = z - REACH - 1 >> 4;
        for (int i = 0; i < 16; i++) chunks[i] = world.getChunkFromChunkCoords(chunkX + (i & 3), chunkZ + (i >> 2));
    }

    private Chunk chunk(int px, int pz) {
        return chunks[(x + px - HALF >> 4) - chunkX | (z + pz - HALF >> 4) - chunkZ << 2];
    }
}
