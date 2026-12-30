package dev.sui.gui;

import dev.sui.feature.colorgrading.ColorGradingModule;
import dev.sui.sapphire.Gfx;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Draws a piece of the title screen's scenery with the colors of a look, for the Color Grading page. The corners are
 * rounded.
 */
final class ColorPreview {
  private static final ResourceLocation SCENE = new ResourceLocation("sapphire", "ui/panorama/0.png");

  /**
   * The part of the scenery that is shown, as its middle and width.
   */
  private static final float MIDDLE = 0.55F;
  private static BufferedImage scene;
  private static boolean failed;

  private final float wide;
  private int width, height;
  private int[] plain, values;
  private DynamicTexture texture;
  private ResourceLocation location;

  /**
   * @param wide How much of the scenery's width is shown, where 1 is all of it.
   */
  ColorPreview(float wide) {
    this.wide = wide;
  }

  /**
   * Draws a part of the picture. Coordinates are in GUI units.
   *
   * @param from The left of the visible part, from 0 to 1.
   * @param to The right of the visible part, from 0 to 1.
   */
  void draw(float x, float y, float w, float h, float radius, float pixels, int[] look, float from, float to, int argb) {
    if (failed || to <= from) return;
    try {
      int pw = Math.max(8, Math.min(900, Math.round(w * pixels))), ph = Math.max(8, Math.round(pw * h / w));
      if (texture == null || pw != width || ph != height) build(pw, ph, radius * pw / w);
      if (!Arrays.equals(values, look)) {
        ColorGradingModule.grade(plain, texture.getTextureData(), look);
        texture.updateDynamicTexture();
        values = look.clone();
      }
      Minecraft.getMinecraft().getTextureManager().bindTexture(location);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      Gfx.texturedQuad(x + w * from, y, w * (to - from), h, from, 0, to, 1, argb);
    } catch (Exception error) {
      failed = true;
      dev.sui.Sui.reportOnce("color preview", error);
    }
  }

  private void build(int pw, int ph, float radius) throws java.io.IOException {
    if (scene == null)
      try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(SCENE).getInputStream()) {
        scene = ImageIO.read(in);
      }
    int sw = Math.round(scene.getWidth() * wide), sh = Math.min(scene.getHeight(), Math.round(sw * ph / (float) pw));
    int left = (scene.getWidth() - sw) / 2, top = Math.max(0, Math.min(scene.getHeight() - sh, Math.round(scene.getHeight() * MIDDLE - sh / 2F)));
    BufferedImage out = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setColor(Color.WHITE);
    g.fill(new RoundRectangle2D.Float(0, 0, pw, ph, 2 * radius, 2 * radius));
    g.setComposite(AlphaComposite.SrcIn);
    g.drawImage(scene, 0, 0, pw, ph, left, top, left + sw, top + sh, null);
    g.dispose();
    plain = out.getRGB(0, 0, pw, ph, null, 0, pw);
    if (location != null) Minecraft.getMinecraft().getTextureManager().deleteTexture(location);
    texture = new DynamicTexture(pw, ph);
    location = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("sapphire_colors", texture);
    width = pw;
    height = ph;
    values = null;
  }
}
