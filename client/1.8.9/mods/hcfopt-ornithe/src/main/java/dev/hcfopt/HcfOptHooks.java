package dev.hcfopt;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBanner;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.tileentity.TileEntitySkull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The decisions shared by the mixins.
 *
 * <p>All public methods leave the game's behavior alone on failure.
 */
public final class HcfOptHooks {
    /**
     * The overlay method, which no longer takes a texture manager on 1.8.9.
     */
    public static final String ITEM_OVERLAY = "renderItemOverlayIntoGUI(Lnet/minecraft/client/gui/FontRenderer;"
        + "Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V";

    private static int clientTick;
    private static int farParticleSpawns;
    private static final int[] NO_IDS = new int[0];
    private static volatile int[] admittedItemIds = NO_IDS;

    /**
     * Whether there are no more item entities than the render cap, so that no sorting is needed.
     */
    private static volatile boolean admitAllItems = true;

    private static double[] scratchDist = new double[0];
    private static long[] scratchKeys = new long[0];
    private static int[] idsSpare;

    private static final AtomicInteger clientTasks = new AtomicInteger();
    private static boolean admissionValid, admissionOn;
    private static int admissionTick, admissionTasks, admissionListSize, admissionMax;
    private static List<Entity> admissionList;
    private static Entity admissionCamera;
    private static double admissionX, admissionY, admissionZ;

    private HcfOptHooks() { }

    /**
     * The game thread, set at its first tick.
     *
     * <p>DataWatcherReadMixin only reads without a lock there.
     */
    public static Thread clientThread;

    /**
     * Whether DataWatcherReadMixin is on.
     *
     * <p>Follows the master switch each tick, and can be turned off with -Dsapphire.watcherfast=false.
     */
    public static boolean fastWatcherReads;
    private static final boolean WATCHER_FAST = !"false".equalsIgnoreCase(System.getProperty("sapphire.watcherfast"));

    /**
     * Whether every fast read is compared with the game's own lookup (-Dsapphire.watchercheck=true).
     */
    public static final boolean WATCHER_CHECK = Boolean.getBoolean("sapphire.watchercheck");
    private static long watcherChecked, watcherWrong;

    /**
     * Whether ZeroMoves is on.
     *
     * <p>Follows the master switch each tick, and can be turned off with -Dsapphire.zeromove=false.
     */
    public static boolean zeroMoves;

    public static void checkWatcherRead(Object fast, Object vanilla) {
        watcherChecked++;
        if (fast != vanilla) {
            watcherWrong++;
            System.out.println("[watchercheck] MISMATCH fast " + fast + " game " + vanilla);
        }
        if ((watcherChecked & 0xFFFFF) == 0) System.out.println("[watchercheck] reads " + watcherChecked + " wrong " + watcherWrong);
    }

    public static void onTickStart() {
        try {
            if (clientThread == null) clientThread = Thread.currentThread();
            fastWatcherReads = WATCHER_FAST && HcfOptMod.config().masterEnabled;
            zeroMoves = ZeroMoves.ENABLED && HcfOptMod.config().masterEnabled;
            MaterialScans.onTickStart(HcfOptMod.config().masterEnabled);
            clientTick++;
            farParticleSpawns = 0;
        } catch (Throwable t) {
            HcfOptMod.problemOnce("tick-start", t);
        }
        try {
            EntityCollisions.census();
        } catch (Throwable t) {
            HcfOptMod.problemOnce("collision-census", t);
        }
    }

    public static void onFrameStart() {
        try {
            prepareItemAdmission();
            LightQueue.drain();
        } catch (Throwable t) {
            admittedItemIds = NO_IDS;
            admissionValid = false;
            HcfOptMod.problemOnce("frame-start", t);
        }
    }

    public static boolean skipItemTick(EntityItem item) {
        return skipEntityTick(item, HcfOptMod.config().itemTickNearDistance);
    }

    public static boolean skipOrbTick(EntityXPOrb orb) {
        return skipEntityTick(orb, HcfOptMod.config().orbTickNearDistance);
    }

    public static boolean skipMobMovement(EntityLivingBase entity) {
        HcfOptConfig c = HcfOptMod.config();
        if (!active(c.entityTickThrottling) || entity instanceof EntityPlayer || unsafeEntity(entity)) return false;
        Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
        if (camera == null || entity.worldObj == null || !entity.worldObj.isRemote) return false;
        double d2 = squared(entity, camera);
        double safe = Math.max(c.attackSafetyDistance, c.mobTickNearDistance);
        if (d2 <= safe * safe) return false;
        return !ThrottlePolicy.shouldRun(entity.getEntityId(), clientTick, d2, c.mobTickNearDistance);
    }

    private static boolean skipEntityTick(Entity entity, double near) {
        try {
            HcfOptConfig c = HcfOptMod.config();
            if (!active(c.entityTickThrottling) || unsafeEntity(entity) || entity.worldObj == null || !entity.worldObj.isRemote) return false;
            Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
            if (camera == null) return false;
            double d2 = squared(entity, camera);
            double safe = Math.max(c.attackSafetyDistance, near);
            if (d2 <= safe * safe) return false;
            return !ThrottlePolicy.shouldRun(entity.getEntityId(), clientTick, d2, near);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("entity-throttle", t);
            return false;
        }
    }

    private static boolean unsafeEntity(Entity entity) {
        Minecraft mc = Minecraft.getMinecraft();
        return entity == mc.thePlayer || entity == mc.getRenderViewEntity() || entity.ridingEntity != null || entity.riddenByEntity != null;
    }

    public static boolean skipTileTick(TileEntity tile) {
        try {
            HcfOptConfig c = HcfOptMod.config();
            if (!active(c.tileTickOptimization) || tile.getWorld() == null || !tile.getWorld().isRemote) return false;
            if (tile instanceof TileEntityHopper) return true;
            if (tile instanceof TileEntityFurnace) return farFromTile(tile, 8.0);
            if (tile instanceof TileEntityChest || tile instanceof TileEntityEnderChest) {
                if (!farFromTile(tile, c.chestTickFullDistance)) return false;
                return Math.floorMod(tile.getPos().hashCode() + clientTick, c.distantChestTickInterval) != 0;
            }
            return false;
        } catch (Throwable t) {
            HcfOptMod.problemOnce("tile-tick", t);
            return false;
        }
    }

    public static boolean skipTileRender(TileEntity tile) {
        try {
            HcfOptConfig c = HcfOptMod.config();
            if (!active(c.tileRenderDistance)) return false;
            double distance = -1.0;
            if (tile instanceof TileEntitySign) distance = c.signRenderDistance;
            else if (tile instanceof TileEntityChest || tile instanceof TileEntityEnderChest) distance = c.chestRenderDistance;
            else if (tile instanceof TileEntitySkull) distance = c.skullRenderDistance;
            else if (tile instanceof TileEntityBanner) distance = c.bannerRenderDistance;
            return distance >= 0.0 && farFromTile(tile, distance);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("tile-render-distance", t);
            return false;
        }
    }

    public static boolean allowItemRender(EntityItem item) {
        try {
            HcfOptConfig c = HcfOptMod.config();
            if (!active(c.itemRenderCap) || admitAllItems) return true;
            Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
            if (camera != null && squared(item, camera) <= c.itemRenderNearExemptionDistance * c.itemRenderNearExemptionDistance) return true;
            return Arrays.binarySearch(admittedItemIds, item.getEntityId()) >= 0;
        } catch (Throwable t) {
            HcfOptMod.problemOnce("item-render-cap", t);
            return true;
        }
    }

    private static int liveParticles(List<EntityFX>[][] layers) {
        int live = 0;
        if (layers != null) {
            for (List<EntityFX>[] layer : layers) if (layer != null) for (List<EntityFX> list : layer) if (list != null) live += list.size();
        }
        return live;
    }

    /**
     * Whether a particle may spawn.
     *
     * <p>Live particles are only counted when the cheap distance checks cannot decide.
     */
    public static boolean allowParticle(EntityFX particle, List<EntityFX>[][] layers) {
        try {
            HcfOptConfig c = HcfOptMod.config();
            if (!active(c.particleCaps)) return true;
            Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
            if (camera == null) return true;
            double d2 = squared(particle, camera);
            if (d2 <= c.particleNearExemptionDistance * c.particleNearExemptionDistance) return true;
            if (d2 > c.particleMaxDistance * c.particleMaxDistance) return false;
            if (liveParticles(layers) >= c.maxFarParticles || farParticleSpawns >= c.maxFarParticleSpawnsPerTick) return false;
            farParticleSpawns++;
            return true;
        } catch (Throwable t) {
            HcfOptMod.problemOnce("particle-cap", t);
            return true;
        }
    }

    private static boolean active(boolean toggle) {
        return HcfOptMod.config().masterEnabled && toggle;
    }

    private static final boolean SARCIO = modLoaded("sarcio");

    private static boolean modLoaded(String id) {
        try {
            return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(id);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Whether {@code ActiveChunksMixin} replaces the game's per-tick active chunk list.
     */
    public static boolean activeChunkCache() {
        return !SARCIO && active(HcfOptMod.config().activeChunkCache);
    }

    /**
     * Whether dead particles are looked up in a set when they are removed (see {@link DeadParticles}).
     */
    public static boolean fastParticleRemoval() {
        return !SARCIO && active(HcfOptMod.config().fastParticleRemoval);
    }

    private static double squared(Entity a, Entity b) {
        double x = a.posX - b.posX, y = a.posY - b.posY, z = a.posZ - b.posZ;
        return x * x + y * y + z * z;
    }

    private static boolean farFromTile(TileEntity tile, double distance) {
        Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
        if (camera == null) return false;
        double x = tile.getPos().getX() + 0.5 - camera.posX;
        double y = tile.getPos().getY() + 0.5 - camera.posY;
        double z = tile.getPos().getZ() + 0.5 - camera.posZ;
        return x * x + y * y + z * z > distance * distance;
    }

    /**
     * Works out which items are drawn this frame.
     *
     * <p>Item positions and the entity list only change inside a client tick, and on 1.8.9 in the packet tasks counted by
     * {@link #onClientTask}. The result is kept until one of these, the camera or the cap settings change.
     */
    private static void prepareItemAdmission() {
        HcfOptConfig c = HcfOptMod.config();
        Minecraft mc = Minecraft.getMinecraft();
        List<Entity> all = mc.theWorld == null ? null : mc.theWorld.loadedEntityList;
        Entity camera = mc.getRenderViewEntity();
        boolean on = active(c.itemRenderCap) && all != null && camera != null;
        int tasks = clientTasks.get();
        if (admissionValid && on == admissionOn && (!on || clientTick == admissionTick && tasks == admissionTasks && all == admissionList
                && all.size() == admissionListSize && camera == admissionCamera && camera.posX == admissionX && camera.posY == admissionY
                && camera.posZ == admissionZ && c.maxRenderedItems == admissionMax)) {
            return;
        }
        admissionValid = false;
        admissionOn = on;
        admissionTick = clientTick;
        admissionTasks = tasks;
        admissionList = all;
        admissionCamera = camera;
        admissionMax = c.maxRenderedItems;
        if (on) {
            admissionListSize = all.size();
            admissionX = camera.posX;
            admissionY = camera.posY;
            admissionZ = camera.posZ;
            selectAdmittedItems(all, camera, c.maxRenderedItems);
        } else {
            admittedItemIds = NO_IDS;
            admitAllItems = true;
        }
        admissionValid = true;
    }

    /**
     * Invoked for each packet task the client runs between frames on 1.8.9.
     *
     * <p>1.7.10 handles packets inside the tick.
     */
    public static void onClientTask() {
        clientTasks.incrementAndGet();
    }

    private static void selectAdmittedItems(List<Entity> all, Entity camera, int max) {
        int total = 0;
        for (int i = 0, n = all.size(); i < n; i++) if (all.get(i) instanceof EntityItem) total++;
        if (total <= max) {
            admittedItemIds = NO_IDS;
            admitAllItems = true;
            return;
        }
        // selects the nearest `limit` items, where ties keep the list order
        if (scratchDist.length < total) { scratchDist = new double[total + 64]; scratchKeys = new long[total + 64]; }
        final double[] dist = scratchDist;
        final long[] keys = scratchKeys;
        int k = 0;
        for (int i = 0, n = all.size(); i < n; i++) {
            Entity e = all.get(i);
            if (e instanceof EntityItem) {
                double d = squared(e, camera);
                dist[k] = d;
                keys[k] = Double.doubleToLongBits(d);
                k++;
            }
        }
        int limit = Math.min(max, k);
        int[] ids = idsBuffer(limit);
        int out = 0;
        if (limit > 0) {
            double threshold = Double.longBitsToDouble(SmallestSelect.kth(keys, k, limit - 1));
            int below = 0;
            for (int i = 0; i < k; i++) if (dist[i] < threshold) below++;
            int ties = limit - below;
            int idx = 0;
            for (int i = 0, n = all.size(); i < n; i++) {
                Entity e = all.get(i);
                if (!(e instanceof EntityItem)) continue;
                double d = dist[idx++];
                if (d < threshold || (d == threshold && ties-- > 0)) ids[out++] = e.getEntityId();
            }
            Arrays.sort(ids, 0, out);
            if (out != limit) ids = Arrays.copyOf(ids, out);
        }
        admittedItemIds = ids;
        admitAllItems = false;
    }

    /**
     * Returns one of two id arrays of exactly {@code length}, never the one currently published.
     */
    private static int[] idsBuffer(int length) {
        int[] spare = idsSpare;
        if (spare == null || spare.length != length) spare = new int[length];
        int[] published = admittedItemIds;
        idsSpare = published.length == length ? published : null;
        return spare;
    }
}
