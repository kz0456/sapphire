package dev.fastpacks.gui;

import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

/**
 * A picture that only exists on the graphics card.
 *
 * <p>Minecraft's {@code DynamicTexture} keeps a second copy in memory, and its texture manager never forgets a deleted
 * texture, so the memory use of previews would grow with every visit. The names of deleted textures are reused.
 */
final class PackPicture extends AbstractTexture {
    private static final ArrayDeque<ResourceLocation> FREE = new ArrayDeque<>();
    private static int made;

    private PackPicture(BufferedImage image) { TextureUtil.uploadTextureImage(getGlTextureId(), image); }

    @Override public void loadTexture(IResourceManager resources) {}

    static ResourceLocation add(BufferedImage image) {
        ResourceLocation name = FREE.poll();
        if (name == null) name = new ResourceLocation("fastpacks", "preview/" + made++);
        Minecraft.getMinecraft().getTextureManager().loadTexture(name, new PackPicture(image));
        return name;
    }

    static void delete(ResourceLocation name) {
        Minecraft.getMinecraft().getTextureManager().deleteTexture(name);
        FREE.add(name);
    }
}
