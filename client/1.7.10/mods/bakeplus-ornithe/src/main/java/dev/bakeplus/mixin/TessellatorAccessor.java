package dev.bakeplus.mixin;

import net.minecraft.client.renderer.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Tessellator.class)
public interface TessellatorAccessor {
    @Accessor("xOffset")
    double bakeplus$xOffset();

    @Accessor("yOffset")
    double bakeplus$yOffset();

    @Accessor("zOffset")
    double bakeplus$zOffset();
}
