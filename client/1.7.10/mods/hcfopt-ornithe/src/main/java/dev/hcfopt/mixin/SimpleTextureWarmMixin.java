package dev.hcfopt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.hcfopt.HcfOptMod;
import dev.hcfopt.TextureWarmer;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.awt.image.BufferedImage;
import java.io.InputStream;

/**
 * Hands the texture warmer's decoded pixels to SimpleTexture, which then skips decoding the PNG.
 */
@Mixin(SimpleTexture.class)
abstract class SimpleTextureWarmMixin {
    @Shadow @Final protected ResourceLocation textureLocation;

    @WrapOperation(method = "loadTexture", at = @At(value = "INVOKE",
            target = "Ljavax/imageio/ImageIO;read(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;"), require = 0)
    private BufferedImage hcfopt$decoded(InputStream in, Operation<BufferedImage> original) {
        BufferedImage image = null;
        try {
            image = TextureWarmer.take(textureLocation);
        } catch (Throwable t) {
            HcfOptMod.problemOnce("texture warmer take", t);
        }
        return image != null ? image : original.call(in);
    }
}
