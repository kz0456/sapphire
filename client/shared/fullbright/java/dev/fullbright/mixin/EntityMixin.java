package dev.fullbright.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.fullbright.DynamicLights;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Lights entities and particles near a moving light.
 *
 * <p>Has to come after Sarcio, which keeps the light of an entity for a tick. No tick passes in a paused clip.
 */
@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityMixin {
    @Shadow public double posX;
    @Shadow public double posY;
    @Shadow public double posZ;

    @WrapMethod(method = "getBrightnessForRender", require = 0)
    private int fullbright$light(float partialTicks, Operation<Integer> original) {
        return DynamicLights.brighten(original.call(partialTicks), posX, posY, posZ);
    }
}
