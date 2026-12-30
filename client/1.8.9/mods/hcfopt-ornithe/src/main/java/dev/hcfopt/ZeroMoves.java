package dev.hcfopt;

import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Skips the collision query of a client entity move whose vector is exactly zero.
 *
 * <p>{@code Entity.moveEntity} only uses the boxes to shorten the move, so with a zero vector it ends the same whatever
 * the query finds. Still squids, other stopped mobs and suspended particles would each pay for a block walk and an
 * entity scan every tick.
 *
 * <p>The query's only other effect is the world border flag it sets on the mover, which {@link #skip} sets the same way.
 * Everything after the query (position, collision flags, fall state, block callbacks, fire and water checks) still
 * runs.
 *
 * <p>{@code -Dsapphire.zeromovecheck=true} runs the real query on every skip and compares, and
 * {@code -Dsapphire.zeromove=false} turns this off.
 */
public final class ZeroMoves {
    static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("sapphire.zeromove"));
    public static final boolean CHECK = Boolean.getBoolean("sapphire.zeromovecheck");
    private static final List<AxisAlignedBB> NONE = Collections.emptyList();
    private static long checked, wrong;
    private static final Map<Class<?>, long[]> byClass = new HashMap<>();

    private ZeroMoves() { }

    /**
     * Performs the redirected query in {@code Entity.moveEntity}, where x, y and z are the move vector at that point.
     */
    public static List<AxisAlignedBB> query(World world, Entity mover, AxisAlignedBB box, double x, double y, double z) {
        if (x != 0.0 || y != 0.0 || z != 0.0 || !HcfOptHooks.zeroMoves || !world.isRemote || Thread.currentThread() != HcfOptHooks.clientThread) {
            return world.getCollidingBoundingBoxes(mover, box);
        }
        if (CHECK) return check(world, mover, box, x, y, z);
        setBorderFlag(world, mover, box);
        return NONE;
    }

    /**
     * Sets the world border flag of the mover, which the query does besides collecting boxes.
     */
    private static void setBorderFlag(World world, Entity mover, AxisAlignedBB box) {
        int x0 = MathHelper.floor_double(box.minX), x1 = MathHelper.floor_double(box.maxX + 1.0);
        int y0 = MathHelper.floor_double(box.minY), y1 = MathHelper.floor_double(box.maxY + 1.0);
        int z0 = MathHelper.floor_double(box.minZ), z1 = MathHelper.floor_double(box.maxZ + 1.0);
        if (y0 - 1 >= y1) return;
        WorldBorder border = world.getWorldBorder();
        boolean wasOutside = mover.isOutsideBorder();
        boolean inside = world.isInsideBorder(border, mover);
        // the query leaves the flag alone
        if (wasOutside != inside) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int bx = x0; bx < x1; bx++) {
            for (int bz = z0; bz < z1; bz++) {
                if (world.isBlockLoaded(pos.set(bx, 64, bz))) {
                    mover.setOutsideBorder(!inside);
                    return;
                }
            }
        }
    }

    private static List<AxisAlignedBB> check(World world, Entity mover, AxisAlignedBB box, double x, double y, double z) {
        boolean flagBefore = mover.isOutsideBorder();
        setBorderFlag(world, mover, box);
        boolean predicted = mover.isOutsideBorder();
        mover.setOutsideBorder(flagBefore);
        List<AxisAlignedBB> boxes = world.getCollidingBoundingBoxes(mover, box);
        boolean ok = mover.isOutsideBorder() == predicted;
        AxisAlignedBB own = mover.getEntityBoundingBox();
        for (int i = 0, n = boxes.size(); i < n && ok; i++) {
            AxisAlignedBB b = boxes.get(i);
            ok = same(b.calculateYOffset(own, y), y) && same(b.calculateXOffset(own, x), x) && same(b.calculateZOffset(own, z), z);
        }
        checked++;
        long[] counts = byClass.get(mover.getClass());
        if (counts == null) byClass.put(mover.getClass(), counts = new long[1]);
        counts[0]++;
        if (!ok) {
            wrong++;
            System.out.println("[zeromovecheck] MISMATCH " + mover.getClass().getName() + " boxes " + boxes.size());
        }
        if ((checked & 0xFFFF) == 0) System.out.println("[zeromovecheck] skips " + checked + " wrong " + wrong + " by class " + names());
        // check mode keeps the game's own result
        return boxes;
    }

    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    private static String names() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Class<?>, long[]> e : byClass.entrySet()) out.append(e.getKey().getSimpleName()).append('=').append(e.getValue()[0]).append(' ');
        return out.toString();
    }
}
