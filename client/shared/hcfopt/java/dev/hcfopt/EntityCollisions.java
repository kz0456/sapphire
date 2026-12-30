package dev.hcfopt;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.world.World;

import java.util.List;

/**
 * Skips the entities in a collision query while none in that world can add a box to it.
 *
 * <p>In both versions, only boats and minecarts return a collision box. Without any of them, the query returns the same
 * result, but checks every item against every other one near it each tick, which is slow for large piles.
 *
 * <p>Once per client tick, the loaded entities are searched for boats and minecarts. In between, {@code Chunk.addEntity}
 * reports new ones, which turns this off until the next search.
 */
public final class EntityCollisions {
    /**
     * The client world that had no boat or minecart in the last search and received none since, or null.
     */
    private static World clearWorld;

    private EntityCollisions() { }

    static void census() {
        clearWorld = null;
        World world = Minecraft.getMinecraft().theWorld;
        if (world == null || !world.isRemote || !HcfOptMod.config().masterEnabled) return;
        List<Entity> entities = world.loadedEntityList;
        for (int i = 0, n = entities.size(); i < n; i++) {
            if (addsBoxes(entities.get(i))) return;
        }
        clearWorld = world;
    }

    /**
     * Invoked for every entity added to a chunk, on the client and the server.
     */
    public static void onChunkEntityAdded(Entity entity) {
        if (addsBoxes(entity)) clearWorld = null;
    }

    /**
     * Whether nearby entities can be left out of the collision query of {@code mover} without changing its result.
     */
    public static boolean skipEntityScan(World world, Entity mover) {
        return world == clearWorld && mover != null && !addsBoxes(mover);
    }

    private static boolean addsBoxes(Object entity) {
        return entity instanceof EntityBoat || entity instanceof EntityMinecart;
    }
}
