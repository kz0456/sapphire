package dev.fullbright;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

/**
 * What the two game versions name differently.
 */
final class GameAccess {
    private GameAccess() {}

    static Entity view(Minecraft mc) {
        return mc.getRenderViewEntity();
    }

    static double feet(Entity entity) {
        return entity.getEntityBoundingBox().minY;
    }
}
