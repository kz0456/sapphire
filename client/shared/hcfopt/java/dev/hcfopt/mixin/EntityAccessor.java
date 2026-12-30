package dev.hcfopt.mixin;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Gives access to {@code setRotation}, which is in {@code Entity} and cannot be shadowed from {@code EntityLivingBase}.
 */
@Mixin(Entity.class)
public interface EntityAccessor {
    @Invoker("setRotation")
    void hcfopt$setRotation(float yaw, float pitch);
}
