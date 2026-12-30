package dev.hcfopt.mixin;

import net.minecraft.client.resources.AbstractResourcePack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.io.File;

/**
 * Exposes the files of a pack to the texture warmer, which looks for textures that only the pack has.
 */
@Mixin(AbstractResourcePack.class)
public interface ResourcePackFileAccess {
    @Accessor("resourcePackFile")
    File hcfopt$file();
}