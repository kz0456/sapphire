package dev.hcfopt;

import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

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
 * <p>Everything after the query (position, collision flags, fall state, block callbacks, fire and water checks) still
 * runs.
 *
 * <p>{@code -Dsapphire.zeromovecheck=true} runs the real query on every skip and compares, and
 * {@code -Dsapphire.zeromove=false} turns this off.
 */
public final class ZeroMoves {
    static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("sapphire.zeromove"));
    public static final boolean CHECK = Boolean.getBoolean("sapphire.zeromovecheck");
    private static long checked, wrong;
    private static final Map<Class<?>, long[]> byClass = new HashMap<>();

    private ZeroMoves() { }

    /**
     * Performs the redirected query in {@code Entity.moveEntity}, where x, y and z are the move vector at that point.
     */
    @SuppressWarnings("rawtypes")
    public static List query(World world, Entity mover, AxisAlignedBB box, double x, double y, double z) {
        if (x != 0.0 || y != 0.0 || z != 0.0 || !HcfOptHooks.zeroMoves || !world.isRemote || Thread.currentThread() != HcfOptHooks.clientThread) {
            return world.getCollidingBoundingBoxes(mover, box);
        }
        if (CHECK) return check(world, mover, box, x, y, z);
        return Collections.emptyList();
    }

    @SuppressWarnings("rawtypes")
    private static List check(World world, Entity mover, AxisAlignedBB box, double x, double y, double z) {
        List boxes = world.getCollidingBoundingBoxes(mover, box);
        boolean ok = true;
        AxisAlignedBB own = mover.boundingBox;
        for (int i = 0, n = boxes.size(); i < n && ok; i++) {
            AxisAlignedBB b = (AxisAlignedBB) boxes.get(i);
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
