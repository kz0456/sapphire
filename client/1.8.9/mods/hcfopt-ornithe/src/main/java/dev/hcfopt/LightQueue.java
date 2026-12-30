package dev.hcfopt;

import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraft.world.chunk.EmptyChunk;

/**
 * Spreads the light updates of the client world over several frames.
 *
 * <p>The client relights around every changed block right away, and one packet with many changes can take 10 to 20 ms on
 * the game thread. Here repeated requests merge, and the queue is worked off at the start of each frame within a small
 * time budget that grows with the backlog. {@link LightFill} spreads a long update further.
 *
 * <p>Can be turned off with -Dsapphire.lightqueue=false.
 */
public final class LightQueue {
    public static boolean enabled = !"false".equalsIgnoreCase(System.getProperty("sapphire.lightqueue"));

    private static final long BUDGET_NS = 300_000L;
    private static final long MOST_NS = 2_000_000L;

    /**
     * The part of a frame that light may take, within the limits above.
     */
    private static final double SHARE = 0.1, BACKLOG_SHARE = 0.3;
    private static final int BACKLOG = 2048;

    /**
     * The update being worked on, which can take several frames.
     */
    private static final LightFill fill = new LightFill();
    private static long filling;
    private static boolean again;

    /**
     * The ring of pending requests.
     */
    private static final int CAPACITY = 1 << 16;
    private static final long[] ring = new long[CAPACITY];
    private static int head;
    private static int size;
    private static final LongSet pending = new LongSet(1 << 17);

    private static World world;
    private static boolean draining;
    private static long lastDrain;
    private static double frameNanos = 4_000_000.0;

    private LightQueue() { }

    /**
     * Queues an update.
     *
     * @return Whether it was queued, in which case the caller must not run it.
     */
    public static boolean defer(World target, EnumSkyBlock type, BlockPos pos) {
        if (!enabled || draining || ReplayState.active || target == null || !target.isRemote || pos == null) return false;
        Minecraft mc = Minecraft.getMinecraft();
        // a preview or another client world is lit right away
        if (mc == null || target != mc.theWorld) return false;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (y < 0 || y > 255) return false;
        if (target != world) {
            clear();
            world = target;
        }
        // when full, the update runs right away like in the game
        if (size >= CAPACITY) return false;
        long key = pack(type, x, y, z);
        // already waiting
        if (!pending.add(key)) return true;
        ring[(head + size) & (CAPACITY - 1)] = key;
        size++;
        return true;
    }

    /**
     * Works off queued updates.
     *
     * <p>Invoked at the start of every frame.
     */
    public static void drain() {
        long start = System.nanoTime();
        frameNanos += (Math.min(start - lastDrain, 50_000_000L) - frameNanos) * 0.05;
        lastDrain = start;
        if (size == 0 && !fill.active()) return;
        Minecraft mc = Minecraft.getMinecraft();
        World current = mc == null ? null : mc.theWorld;
        if (current == null || current != world) {
            clear();
            return;
        }
        long share = (long) (frameNanos * (size > BACKLOG ? BACKLOG_SHARE : SHARE));
        // a replay must not show light that is still on its way
        long budget = ReplayState.active ? Long.MAX_VALUE : Math.max(BUDGET_NS, Math.min(MOST_NS, share));
        long deadline = start + budget;
        draining = true;
        try {
            do {
                if (!fill.active() && !next(current)) continue;
                if (!fill.step(deadline)) break;
                // blocks or chunks changed while the update was paused, so it is done once more
                if (fill.disturbed() && !again && size < CAPACITY && pending.add(filling)) {
                    ring[(head + size) & (CAPACITY - 1)] = filling;
                    size++;
                    again = true;
                } else {
                    again = false;
                }
            } while (size > 0 && System.nanoTime() - deadline < 0);
        } catch (Throwable t) {
            clear();
            enabled = false;
            HcfOptMod.problemOnce("light-queue", t);
        } finally {
            draining = false;
        }
        // do not hold on to the world when nothing is waiting
        if (size == 0 && !fill.active()) world = null;
    }

    /**
     * Starts the next queued update.
     *
     * @return False when it needs no work.
     */
    private static boolean next(World current) {
        long key = ring[head];
        head = (head + 1) & (CAPACITY - 1);
        size--;
        pending.remove(key);
        // the chunk has unloaded, and relighting against the empty placeholder would darken its neighbors
        if (current.getChunkProvider().provideChunk(x(key) >> 4, z(key) >> 4) instanceof EmptyChunk) return false;
        filling = key;
        return fill.begin(current, type(key), x(key), y(key), z(key));
    }

    public static int pendingCount() {
        return size;
    }

    private static void clear() {
        head = 0;
        size = 0;
        pending.clear();
        fill.forget();
        world = null;
    }

    /**
     * Packs a request into 1 bit for the type, 8 bits for y and 27 bits each for x and z.
     */
    private static long pack(EnumSkyBlock type, int x, int y, int z) {
        return ((long) (type == EnumSkyBlock.SKY ? 1 : 0) << 62) | ((long) (y & 0xFF) << 54)
                | ((long) (x & 0x7FFFFFF) << 27) | (long) (z & 0x7FFFFFF);
    }

    private static EnumSkyBlock type(long key) {
        return ((key >>> 62) & 1) == 1 ? EnumSkyBlock.SKY : EnumSkyBlock.BLOCK;
    }

    private static int y(long key) {
        return (int) ((key >>> 54) & 0xFF);
    }

    private static int x(long key) {
        return ((int) ((key >>> 27) & 0x7FFFFFF) << 5) >> 5;
    }

    private static int z(long key) {
        return ((int) (key & 0x7FFFFFF) << 5) >> 5;
    }

    /**
     * An open-addressing set of longs.
     *
     * <p>Keys never have the top bit set, as -1 marks a free slot.
     */
    private static final class LongSet {
        private static final long FREE = -1L;
        private final long[] slots;
        private final int mask;
        private int used;

        LongSet(int capacity) {
            slots = new long[capacity];
            mask = capacity - 1;
            java.util.Arrays.fill(slots, FREE);
        }

        boolean add(long key) {
            int i = mix(key) & mask;
            while (true) {
                long k = slots[i];
                if (k == FREE) {
                    slots[i] = key;
                    used++;
                    return true;
                }
                if (k == key) return false;
                i = (i + 1) & mask;
            }
        }

        void remove(long key) {
            int i = mix(key) & mask;
            while (true) {
                long k = slots[i];
                if (k == FREE) return;
                if (k == key) break;
                i = (i + 1) & mask;
            }
            // backward-shift deletion keeps every probe chain unbroken
            int gap = i;
            int j = i;
            while (true) {
                j = (j + 1) & mask;
                long k = slots[j];
                if (k == FREE) break;
                int home = mix(k) & mask;
                boolean between = gap <= j ? (gap < home && home <= j) : (gap < home || home <= j);
                if (!between) {
                    slots[gap] = k;
                    gap = j;
                }
            }
            slots[gap] = FREE;
            used--;
        }

        void clear() {
            if (used == 0) return;
            java.util.Arrays.fill(slots, FREE);
            used = 0;
        }

        private static int mix(long key) {
            long h = key * 0x9E3779B97F4A7C15L;
            return (int) (h ^ (h >>> 32));
        }
    }
}
