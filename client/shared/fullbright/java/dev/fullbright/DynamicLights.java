package dev.fullbright;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * Lets held and dropped torches, and anything on fire, light up what is around them.
 *
 * <p>The light of the world itself is never changed, so no chunk is built again. The renderer brightens the blocks near a
 * light while it draws them, and everything else asks {@link #brighten} for its light.
 */
public final class DynamicLights {
    /**
     * The most lights at a time, which has to match MAX_LIGHTS in the renderer. The nearest ones are kept.
     */
    private static final int MOST = 16;

    /**
     * How far from the camera a light can be, in blocks.
     */
    private static final double REACH = 96;

    private static final int BURNING = 13;

    /**
     * Set by the card in the Sapphire menu.
     */
    public static volatile boolean enabled;

    /**
     * The x, y, z and light level of each light, nearest first.
     */
    private static final double[] lights = new double[MOST * 4];
    private static final double[] distances = new double[MOST];
    private static int count;

    private static MethodHandle renderer;
    private static boolean looked;

    private DynamicLights() {}

    /**
     * Finds the lights of this frame.
     *
     * <p>Invoked before the world is drawn.
     */
    public static void collect(float partialTicks) {
        int before = count;
        count = 0;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            Entity view = GameAccess.view(mc);
            if (enabled && mc.theWorld != null && view != null) {
                List<?> entities = mc.theWorld.loadedEntityList;
                for (int i = 0; i < entities.size(); i++) add((Entity) entities.get(i), view, partialTicks);
            }
        } catch (Throwable t) {
            count = 0;
            Fullbright.report("dynamic lights", t);
        }
        if (count > 0 || before > 0) send();
    }

    private static void add(Entity entity, Entity view, float partialTicks) {
        int level = level(entity);
        if (level == 0) return;
        double distance = entity.getDistanceSqToEntity(view);
        if (distance > REACH * REACH) return;
        int at = Math.min(count, MOST - 1);
        if (count == MOST && distance >= distances[at]) return;
        for (; at > 0 && distances[at - 1] > distance; at--) {
            distances[at] = distances[at - 1];
            System.arraycopy(lights, (at - 1) * 4, lights, at * 4, 4);
        }
        distances[at] = distance;
        lights[at * 4] = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks;
        lights[at * 4 + 1] = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks
                + GameAccess.feet(entity) - entity.posY + entity.height * 0.7;
        lights[at * 4 + 2] = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks;
        lights[at * 4 + 3] = level;
        if (count < MOST) count++;
    }

    private static int level(Entity entity) {
        int level = 0;
        if (entity instanceof EntityItem) level = level(((EntityItem) entity).getEntityItem());
        else if (entity instanceof EntityLivingBase) level = level(((EntityLivingBase) entity).getHeldItem());
        return level < BURNING && entity.isBurning() ? BURNING : level;
    }

    private static int level(ItemStack stack) {
        Item item = stack == null ? null : stack.getItem();
        if (item == null) return 0;
        if (item == Items.lava_bucket) return 15;
        if (item == Items.blaze_rod || item == Items.fire_charge) return 10;
        if (item == Items.glowstone_dust || item == Items.blaze_powder || item == Items.magma_cream) return 8;
        Block block = Block.getBlockFromItem(item);
        return block == null ? 0 : block.getLightValue();
    }

    /**
     * Returns the light of a place with the lights around it.
     *
     * @param light The block light in the lower half and the sky light in the upper half, both times 16.
     */
    public static int brighten(int light, double x, double y, double z) {
        if (count == 0) return light;
        double most = light & 0xFFFF;
        for (int i = 0; i < count * 4; i += 4) {
            double dx = x - lights[i], dy = y - lights[i + 1], dz = z - lights[i + 2], level = lights[i + 3];
            double square = dx * dx + dy * dy + dz * dz;
            if (square < level * level) most = Math.max(most, (level - Math.sqrt(square)) * 16);
        }
        return light & 0xFFFF0000 | (int) most;
    }

    private static void send() {
        try {
            if (!looked) {
                looked = true;
                renderer = MethodHandles.publicLookup().findStatic(Class.forName("yt.ren.astatine.terrain.TerrainRenderer"), "lights",
                        MethodType.methodType(void.class, double[].class, int.class));
            }
            if (renderer != null) renderer.invokeExact(lights, count);
        } catch (Throwable t) {
            renderer = null;
            Fullbright.report("the renderer's lights", t);
        }
    }
}
