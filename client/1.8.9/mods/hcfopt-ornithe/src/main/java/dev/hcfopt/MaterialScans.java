package dev.hcfopt;

import net.minecraft.block.Block;
import net.minecraft.block.BlockDynamicLiquid;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockStaticLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * Remembers the water and lava box scans of the client world until a block changes.
 *
 * <p>Every mob looks for water and lava around its box several times per tick, and one that stands still asks about the
 * same box every tick. Each answer is kept with the exact box and the world's block generation, which moves on whenever
 * a block or metadata is set or a chunk is filled, loaded or unloaded.
 *
 * <p>For water only the summed flow is remembered. The push on the entity is worked out from it for each call, as in the
 * game. A scan where any other block adds to the flow is not remembered.
 *
 * <p>{@code -Dsapphire.scancheck=true} compares every remembered answer with a fresh one, and
 * {@code -Dsapphire.scanmemo=false} turns this off.
 */
public final class MaterialScans {
    static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("sapphire.scanmemo"));
    public static final boolean CHECK = Boolean.getBoolean("sapphire.scancheck");
    private static final int SIZE = 4096, MASK = SIZE - 1;
    private static final int ACCEL = 1, IN_BB = 2;

    private static final long[] boxes = new long[SIZE * 6];
    private static final Material[] materials = new Material[SIZE];
    private static final byte[] kinds = new byte[SIZE];
    private static final boolean[] answers = new boolean[SIZE];
    private static final double[] flows = new double[SIZE * 3];
    private static final long[] stamps = new long[SIZE];

    /**
     * The current generation. Answers from an older one are forgotten, and 0 is never current.
     */
    private static long generation = 1;
    private static World world;
    private static boolean active;
    private static long hits, misses, checked, wrong;

    private MaterialScans() { }

    /**
     * Invoked on the game thread at the start of every client tick.
     */
    static void onTickStart(boolean masterEnabled) {
        World w = Minecraft.getMinecraft().theWorld;
        if (w != world) {
            world = w;
            generation++;
            java.util.Arrays.fill(materials, null);
        }
        active = ENABLED && masterEnabled && w != null && w.isRemote;
        if (CHECK && (hits + misses) > 0 && (++reportTicks % 200) == 0) {
            System.out.println("[scancheck] scans " + (hits + misses) + " remembered " + hits + " checked " + checked + " wrong " + wrong);
        }
    }

    private static int reportTicks;

    /**
     * Invoked when a block or metadata was set in a chunk of {@code w}.
     *
     * <p>Can be called from any thread and for any world.
     */
    public static void blockChanged(World w) {
        if (w != null && w == world) generation++;
    }

    /**
     * Invoked when a client chunk was filled, loaded or unloaded.
     */
    public static void chunksChanged() {
        generation++;
    }

    public static boolean usable(World w) {
        return active && w == world && Thread.currentThread() == HcfOptHooks.clientThread;
    }

    private static int slot(AxisAlignedBB bb, Material material, int kind) {
        long h = Double.doubleToRawLongBits(bb.minX) * 0x9E3779B97F4A7C15L;
        h = (h ^ Double.doubleToRawLongBits(bb.minY)) * 0x9E3779B97F4A7C15L;
        h = (h ^ Double.doubleToRawLongBits(bb.minZ)) * 0x9E3779B97F4A7C15L;
        h = (h ^ Double.doubleToRawLongBits(bb.maxX)) * 0x9E3779B97F4A7C15L;
        h = (h ^ Double.doubleToRawLongBits(bb.maxY)) * 0x9E3779B97F4A7C15L;
        h = (h ^ Double.doubleToRawLongBits(bb.maxZ)) * 0x9E3779B97F4A7C15L;
        h ^= System.identityHashCode(material) * 31L + kind;
        int i = (int) (h ^ h >>> 32);
        return (i ^ i >>> 16) & MASK;
    }

    private static boolean holds(int s, AxisAlignedBB bb, Material material, int kind) {
        int b = s * 6;
        return stamps[s] == generation && kinds[s] == kind && materials[s] == material
                && boxes[b] == Double.doubleToRawLongBits(bb.minX) && boxes[b + 1] == Double.doubleToRawLongBits(bb.minY)
                && boxes[b + 2] == Double.doubleToRawLongBits(bb.minZ) && boxes[b + 3] == Double.doubleToRawLongBits(bb.maxX)
                && boxes[b + 4] == Double.doubleToRawLongBits(bb.maxY) && boxes[b + 5] == Double.doubleToRawLongBits(bb.maxZ);
    }

    private static void store(int s, AxisAlignedBB bb, Material material, int kind, boolean answer) {
        int b = s * 6;
        boxes[b] = Double.doubleToRawLongBits(bb.minX);
        boxes[b + 1] = Double.doubleToRawLongBits(bb.minY);
        boxes[b + 2] = Double.doubleToRawLongBits(bb.minZ);
        boxes[b + 3] = Double.doubleToRawLongBits(bb.maxX);
        boxes[b + 4] = Double.doubleToRawLongBits(bb.maxY);
        boxes[b + 5] = Double.doubleToRawLongBits(bb.maxZ);
        materials[s] = material;
        kinds[s] = (byte) kind;
        answers[s] = answer;
        stamps[s] = generation;
    }

    /**
     * Performs {@code World.handleMaterialAcceleration} with a remembered scan.
     *
     * <p>The caller must have checked {@link #usable}.
     */
    public static boolean accelerate(World w, AxisAlignedBB bb, Material material, Entity entity) {
        int s = slot(bb, material, ACCEL);
        boolean answer;
        Vec3 flow;
        if (holds(s, bb, material, ACCEL)) {
            hits++;
            answer = answers[s];
            flow = new Vec3(flows[s * 3], flows[s * 3 + 1], flows[s * 3 + 2]);
            if (CHECK) {
                Scan fresh = scan(w, bb, material, entity);
                verify(answer == fresh.answer && same(flow.xCoord, fresh.flow.xCoord) && same(flow.yCoord, fresh.flow.yCoord) && same(flow.zCoord, fresh.flow.zCoord), "water push", bb);
            }
        } else {
            misses++;
            Scan fresh = scan(w, bb, material, entity);
            answer = fresh.answer;
            flow = fresh.flow;
            if (fresh.plain) {
                store(s, bb, material, ACCEL, answer);
                flows[s * 3] = flow.xCoord;
                flows[s * 3 + 1] = flow.yCoord;
                flows[s * 3 + 2] = flow.zCoord;
            }
        }
        // the rest of the game's method runs for every call
        if (flow.lengthVector() > 0.0 && entity.isPushedByWater()) {
            flow = flow.normalize();
            double e = 0.014;
            entity.motionX += flow.xCoord * e;
            entity.motionY += flow.yCoord * e;
            entity.motionZ += flow.zCoord * e;
        }
        return answer;
    }

    private static final class Scan {
        boolean answer, plain = true;
        Vec3 flow;
    }

    /**
     * Performs the loop of {@code World.handleMaterialAcceleration}, without the push at the end.
     */
    private static Scan scan(World w, AxisAlignedBB bb, Material materialIn, Entity entityIn) {
        Scan out = new Scan();
        int i = MathHelper.floor_double(bb.minX);
        int j = MathHelper.floor_double(bb.maxX + 1.0);
        int k = MathHelper.floor_double(bb.minY);
        int l = MathHelper.floor_double(bb.maxY + 1.0);
        int m = MathHelper.floor_double(bb.minZ);
        int n = MathHelper.floor_double(bb.maxZ + 1.0);
        Vec3 vec3 = new Vec3(0.0, 0.0, 0.0);
        // the int overload the game calls is private, and this public one passes the same corners to it
        if (!w.isAreaLoaded(new BlockPos(i, k, m), new BlockPos(j, l, n), true)) {
            // the game returns false before the push, and a zero flow pushes nothing
            out.flow = vec3;
            return out;
        }
        boolean bl = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int o = i; o < j; ++o) {
            for (int p = k; p < l; ++p) {
                for (int q = m; q < n; ++q) {
                    double d;
                    pos.set(o, p, q);
                    IBlockState state = w.getBlockState(pos);
                    Block block = state.getBlock();
                    if (block.getMaterial() != materialIn || !((double) l >= (d = (double) ((float) (p + 1) - BlockLiquid.getLiquidHeightPercent(((Integer) state.getValue(BlockLiquid.LEVEL)).intValue()))))) continue;
                    bl = true;
                    Class<?> type = block.getClass();
                    if (type != BlockStaticLiquid.class && type != BlockDynamicLiquid.class) out.plain = false;
                    vec3 = block.modifyAcceleration(w, pos, entityIn, vec3);
                }
            }
        }
        out.answer = bl;
        out.flow = vec3;
        return out;
    }

    /**
     * Performs {@code World.isMaterialInBB} with a remembered scan.
     *
     * <p>The caller must have checked {@link #usable}.
     */
    public static boolean inBox(World w, AxisAlignedBB bb, Material material) {
        int s = slot(bb, material, IN_BB);
        if (holds(s, bb, material, IN_BB)) {
            hits++;
            boolean answer = answers[s];
            if (CHECK) verify(answer == inBoxScan(w, bb, material), "material in box", bb);
            return answer;
        }
        misses++;
        boolean answer = inBoxScan(w, bb, material);
        store(s, bb, material, IN_BB, answer);
        return answer;
    }

    /**
     * Performs the game's {@code World.isMaterialInBB}.
     */
    private static boolean inBoxScan(World w, AxisAlignedBB bb, Material materialIn) {
        int i = MathHelper.floor_double(bb.minX);
        int j = MathHelper.floor_double(bb.maxX + 1.0);
        int k = MathHelper.floor_double(bb.minY);
        int l = MathHelper.floor_double(bb.maxY + 1.0);
        int m = MathHelper.floor_double(bb.minZ);
        int n = MathHelper.floor_double(bb.maxZ + 1.0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int o = i; o < j; ++o) {
            for (int p = k; p < l; ++p) {
                for (int q = m; q < n; ++q) {
                    if (w.getBlockState(pos.set(o, p, q)).getBlock().getMaterial() != materialIn) continue;
                    return true;
                }
            }
        }
        return false;
    }

    private static void verify(boolean ok, String what, AxisAlignedBB bb) {
        checked++;
        if (!ok) {
            wrong++;
            System.out.println("[scancheck] MISMATCH " + what + " " + bb);
        }
    }

    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }
}
