package dev.hcfopt.mixin;

import dev.hcfopt.HcfOptMod;
import dev.hcfopt.TexturePixels;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.image.BufferedImage;

/**
 * Uploads a BufferedImage without vanilla's 16 MB scratch array and without reading each pixel through the color model.
 *
 * <p>The pixels go through vanilla's own int[] upload, which makes the same calls as the BufferedImage path.
 */
@Mixin(TextureUtil.class)
abstract class TextureUploadMixin {
    @Shadow
    private static void uploadTextureSub(int level, int[] data, int width, int height, int x, int y, boolean blur, boolean clamp, boolean mipmap) {
        throw new AssertionError();
    }

    @Inject(method = "uploadTextureImageSubImpl", at = @At("HEAD"), cancellable = true, require = 0)
    private static void hcfopt$uploadImage(BufferedImage image, int x, int y, boolean blur, boolean clamp, CallbackInfo ci) {
        int[] pixels;
        try {
            if (!HcfOptMod.config().masterEnabled) return;
            pixels = TexturePixels.argb(image);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture upload pixels", t);
            return;
        }
        ci.cancel();
        uploadTextureSub(0, pixels, image.getWidth(), image.getHeight(), x, y, blur, clamp, false);
    }
}
