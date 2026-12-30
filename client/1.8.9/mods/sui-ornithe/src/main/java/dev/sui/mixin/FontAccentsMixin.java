package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.sui.Sui;
import dev.sui.font.Accents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws the letters of other languages in the game's own font.
 *
 * <p>Polish letters and French capitals are made from the sheet (see {@link Accents}). Japanese, Korean and Chinese only
 * use the thin unicode font for their own letters, where the game would use it for all text.
 */
@Mixin(FontRenderer.class)
public abstract class FontAccentsMixin {
  @Shadow private boolean unicodeFlag;
  @Shadow private float posX;
  @Shadow private float posY;
  @Shadow @Final private TextureManager renderEngine;
  @Shadow @Final private ResourceLocation locationFontTexture;
  @Unique private Accents sui$accents;
  @Unique private ResourceLocation sui$accentsPicture;

  /**
   * Whether all text uses the unicode font, which only the player's own Force Unicode Font does.
   */
  @ModifyVariable(method = "setUnicodeFlag", at = @At("HEAD"), argsOnly = true)
  private boolean sui$onlyForced(boolean on) {
    return on && Minecraft.getMinecraft().gameSettings.forceUnicodeFont;
  }

  @Inject(method = "readFontTexture", at = @At("RETURN"))
  private void sui$makeAccents(CallbackInfo ci) {
    if (sui$accentsPicture != null) renderEngine.deleteTexture(sui$accentsPicture);
    sui$accents = null;
    sui$accentsPicture = null;
    if (locationFontTexture.getResourcePath().contains("ascii_sga")) return;
    try {
      Accents made = new Accents(TextureUtil.readBufferedImage(
          Minecraft.getMinecraft().getResourceManager().getResource(locationFontTexture).getInputStream()));
      sui$accentsPicture = renderEngine.getDynamicTextureLocation("sapphire_accents", new DynamicTexture(made.image));
      sui$accents = made;
    } catch (Exception unreadable) {
      Sui.reportOnce("accented letters", unreadable);
    }
  }

  @Unique private boolean sui$made(char c) {
    return c >= 0xC0 && !unicodeFlag && sui$accents != null && sui$accents.has(c);
  }

  /**
   * Treats an empty place on the sheet as no place, so that the letter reaches {@link #sui$drawMade}.
   */
  @ModifyExpressionValue(method = "renderChar", at = @At(value = "INVOKE", target = "Ljava/lang/String;indexOf(I)I"))
  private int sui$notOnSheet(int cell, @Local(argsOnly = true) char c) {
    return sui$made(c) ? -1 : cell;
  }

  @Inject(method = "renderUnicodeChar", at = @At("HEAD"), cancellable = true)
  private void sui$drawMade(char c, boolean italic, CallbackInfoReturnable<Float> cir) {
    if (!sui$made(c)) return;
    Accents made = sui$accents;
    renderEngine.bindTexture(sui$accentsPicture);
    float u = made.u(c), v = made.v(c), u2 = u + made.wide(), v2 = v + made.high(), slant = italic ? 1 : 0;
    GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
    GL11.glTexCoord2f(u, v);
    GL11.glVertex3f(posX + slant, posY - 1, 0);
    GL11.glTexCoord2f(u, v2);
    GL11.glVertex3f(posX - slant, posY + 9, 0);
    GL11.glTexCoord2f(u2, v);
    GL11.glVertex3f(posX + 9 + slant, posY - 1, 0);
    GL11.glTexCoord2f(u2, v2);
    GL11.glVertex3f(posX + 9 - slant, posY + 9, 0);
    GL11.glEnd();
    cir.setReturnValue((float) made.advance(c));
  }

  @ModifyReturnValue(method = "getCharWidth", at = @At("RETURN"))
  private int sui$measureMade(int width, char c) {
    return sui$made(c) ? sui$accents.advance(c) : width;
  }

  /**
   * Gives a made letter the shadow and bold offsets of the sheet, not the half steps of the unicode font.
   */
  @ModifyExpressionValue(method = "renderStringAtPos",
      at = @At(value = "INVOKE", target = "Ljava/lang/String;indexOf(I)I", ordinal = 1))
  private int sui$likeSheet(int cell, @Local char c) {
    return sui$made(c) ? 'a' : cell;
  }

  /**
   * Keeps those half steps for the unicode letters.
   */
  @ModifyVariable(method = "renderStringAtPos", at = @At("STORE"), index = 6)
  private float sui$halfStep(float step, @Local(index = 5) int cell) {
    return cell == -1 && Minecraft.getMinecraft().isUnicode() ? 0.5F : step;
  }
}
