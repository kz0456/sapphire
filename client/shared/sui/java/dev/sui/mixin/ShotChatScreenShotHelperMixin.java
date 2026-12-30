package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.Sui;
import dev.sui.feature.shotchat.ShotLinks;
import dev.sui.feature.shotchat.ShotQueue;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.awt.image.RenderedImage;
import java.io.File;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ScreenShotHelper;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Writes screenshots on Sapphire's background queue after reserving the name, and replaces the success message with one
 * that has buttons.
 *
 * <p>Other messages pass unchanged, such as the empty placeholder of a renderer.
 */
@Mixin(ScreenShotHelper.class)
public abstract class ShotChatScreenShotHelperMixin {
  @Shadow private static int[] pixelValues;
  @Unique private static BufferedImage sui$filled;

  /**
   * Copies the rows of a screenshot at once.
   *
   * <p>The game sets each pixel separately, which takes 20 to 30 ms of the frame. This read is the end of its inner loop,
   * which then has nothing left to do.
   */
  @ModifyExpressionValue(
      method = "saveScreenshot(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/shader/Framebuffer;)Lnet/minecraft/util/IChatComponent;",
      at = @At(value = "FIELD", target = "Lnet/minecraft/client/shader/Framebuffer;framebufferWidth:I", opcode = Opcodes.GETFIELD, ordinal = 1),
      require = 0)
  private static int sui$copyRows(int width, @Local(argsOnly = true) Framebuffer drawn, @Local BufferedImage image) {
    if (image == null || image.getWidth() != width || !(image.getRaster().getDataBuffer() instanceof DataBufferInt)) return width;
    if (image != sui$filled) {
      int[] out = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
      int height = image.getHeight(), stride = drawn.framebufferTextureWidth, skip = drawn.framebufferTextureHeight - height;
      for (int y = 0; y < height; y++) System.arraycopy(pixelValues, (y + skip) * stride, out, y * width, width);
      sui$filled = image;
    }
    return 0;
  }

  @WrapOperation(
      method = "saveScreenshot(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/shader/Framebuffer;)Lnet/minecraft/util/IChatComponent;",
      at = @At(value = "INVOKE", target = "Ljavax/imageio/ImageIO;write(Ljava/awt/image/RenderedImage;Ljava/lang/String;Ljava/io/File;)Z"),
      require = 0)
  private static boolean sui$writeLater(RenderedImage image, String format, File file, Operation<Boolean> original) {
    sui$filled = null;
    try {
      if (ShotQueue.saveInBackground(image, format, file)) return true;
    } catch (Throwable error) {
      Sui.reportOnce("Screenshot Message Enhancer background save", error);
    }
    return original.call(image, format, file);
  }

  @ModifyReturnValue(
      method = "saveScreenshot(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/shader/Framebuffer;)Lnet/minecraft/util/IChatComponent;",
      at = @At("RETURN"), require = 0)
  private static IChatComponent sui$ownMessage(IChatComponent message) {
    try {
      return ShotLinks.replaceMessage(message);
    } catch (Throwable error) {
      Sui.reportOnce("Screenshot Message Enhancer message", error);
      return message;
    }
  }
}
