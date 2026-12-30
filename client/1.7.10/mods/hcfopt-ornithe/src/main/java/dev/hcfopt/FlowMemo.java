package dev.hcfopt;

import net.minecraft.block.Block;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * Remembers the water and lava flow vectors worked out during one entity update of the client world.
 *
 * <p>Every mob in water asks for the flow of each liquid block its box touches several times per tick, and its neighbors
 * ask for the same blocks.
 *
 * <p>Lives only while the client world updates its entities, on the game thread. Everything is forgotten whenever a block
 * or metadata is set in that time, as falling blocks and pistons do.
 */
public final class FlowMemo {
    private static final int SIZE = 1024, MASK = SIZE - 1;

    /**
     * Whether every remembered answer is worked out again and compared (-Dsapphire.flowcheck=true).
     */
    public static final boolean CHECK = Boolean.getBoolean("sapphire.flowcheck");

    private static final long[] keys = new long[SIZE];
    private static final Block[] blocks = new Block[SIZE];
    private static final long[] stamps = new long[SIZE];
    private static final double[] values = new double[SIZE * 3];

    /**
     * The current generation. Entries from an older one are forgotten, and 0 is never current.
     */
    private static long generation = 1;
    private static World world;
    private static Thread thread;

    /**
     * The vector handed out for remembered answers.
     *
     * <p>Its only reader adds it to the entity's push straight away.
     */
    private static final Vec3 shared = Vec3.createVectorHelper(0, 0, 0);
    private static long checked, wrong, hits, misses, passes;

    private FlowMemo() { }

    /**
     * Invoked at the start of a world's entity update.
     */
    public static void begin(World w) {
        // the integrated server's worlds must never touch the memo
        if (w == null || !w.isRemote) return;
        generation++;
        if (!HcfOptMod.config().masterEnabled) {
            world = null;
            thread = null;
            return;
        }
        world = w;
        thread = Thread.currentThread();
    }

    /**
     * Invoked at the end of a world's entity update.
     */
    public static void end(World w) {
        if (w == null || w != world) return;
        world = null;
        thread = null;
        generation++;
        if (CHECK && ++passes % 200 == 0) report();
    }

    /**
     * Invoked when a block or metadata was set in a chunk of {@code w}.
     */
    public static void blockChanged(World w) {
        if (w != null && w == world) generation++;
    }

    public static boolean usable(Object access) {
        return access != null && access == world && Thread.currentThread() == thread;
    }

    private static int slot(Block block, int x, int y, int z) {
        long key = key(x, y, z);
        int h = (int) (key ^ key >>> 29) * 0x9E3779B1 ^ System.identityHashCode(block);
        return (h ^ h >>> 16) & MASK;
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (long) y & 0xFFFL;
    }

    /**
     * Returns the remembered flow of this liquid at a position, or null.
     */
    public static Vec3 get(Block block, int x, int y, int z) {
        int s = slot(block, x, y, z);
        if (stamps[s] != generation || blocks[s] != block || keys[s] != key(x, y, z)) {
            misses++;
            return null;
        }
        hits++;
        shared.xCoord = values[s * 3];
        shared.yCoord = values[s * 3 + 1];
        shared.zCoord = values[s * 3 + 2];
        return shared;
    }

    public static void put(Block block, int x, int y, int z, Vec3 flow) {
        int s = slot(block, x, y, z);
        stamps[s] = generation;
        blocks[s] = block;
        keys[s] = key(x, y, z);
        values[s * 3] = flow.xCoord;
        values[s * 3 + 1] = flow.yCoord;
        values[s * 3 + 2] = flow.zCoord;
    }

    /**
     * Compares a remembered answer with a fresh one.
     */
    public static void verify(Vec3 remembered, Vec3 fresh) {
        checked++;
        if (Double.doubleToRawLongBits(remembered.xCoord) != Double.doubleToRawLongBits(fresh.xCoord)
                || Double.doubleToRawLongBits(remembered.yCoord) != Double.doubleToRawLongBits(fresh.yCoord)
                || Double.doubleToRawLongBits(remembered.zCoord) != Double.doubleToRawLongBits(fresh.zCoord)) {
            wrong++;
            System.out.println("[flowcheck] MISMATCH remembered " + remembered + " fresh " + fresh);
        }
    }

    private static void report() {
        System.out.println("[flowcheck] lookups " + (hits + misses) + " remembered " + hits + " checked " + checked + " wrong " + wrong);
    }
}
