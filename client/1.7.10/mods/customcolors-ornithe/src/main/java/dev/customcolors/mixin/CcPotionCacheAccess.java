package dev.customcolors.mixin;

import java.util.HashMap;
import net.minecraft.potion.PotionHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Gives access to vanilla's cache of potion colors by item damage, which is cleared on every resource reload.
 *
 * <p>The field has no MCP name on 1.7.10.
 */
@Mixin(PotionHelper.class)
public interface CcPotionCacheAccess {
    @Accessor("f_68427683")
    static HashMap<?, ?> customcolors$colours() {
        throw new AssertionError();
    }
}
