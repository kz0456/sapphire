package dev.customcolors.mixin;

import java.io.File;
import net.minecraft.client.resources.AbstractResourcePack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Returns the folder or zip of a resource pack, which is used to list its anim/ and mob/ files.
 */
@Mixin(AbstractResourcePack.class)
public interface CcPackFileAccess {
    @Accessor("resourcePackFile")
    File customcolors$file();
}
