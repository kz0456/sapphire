package dev.sui.sapphire;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * Draws square artwork resampled for the size in device pixels it is drawn at.
 *
 * <p>This replaces mipmaps, so a large picture stays smooth when drawn small. The sizes are cached.
 */
public final class Images {
  private static final Map<ResourceLocation, BufferedImage> SOURCES = new HashMap<>();
  private static final Map<String, ResourceLocation> SIZED = new HashMap<>();

  private Images() {}

  /**
   * Draw an image into a square of {@code size} units at (x, y).
   *
   * @param pixels The device pixels per unit.
   */
  public static void draw(ResourceLocation image, float x, float y, float size, float pixels, int argb) {
    int px = Math.max(1, Math.round(size * pixels));
    ResourceLocation sized = sized(image, px);
    Gfx.texture(sized == null ? image : sized, x, y, size, size, argb);
  }

  /**
   * The badge of the player list.
   *
   * <p>It has a fixed size, so no full-size logo is scaled per row.
   */
  private static final ResourceLocation BADGE = new ResourceLocation("sui", "logo_white.png");
  private static final ResourceLocation[] TAB = new ResourceLocation[5];
  private static int lastWidth, lastHeight, lastScale = -1;
  private static boolean lastUnicode;
  private static ResourceLocation current;

  public static ResourceLocation tabBadge() {
    Minecraft mc = Minecraft.getMinecraft();
    int setting = mc.gameSettings.guiScale;
    boolean unicode = mc.isUnicode();
    if (current == null || mc.displayWidth != lastWidth || mc.displayHeight != lastHeight
        || setting != lastScale || unicode != lastUnicode) {
      lastWidth = mc.displayWidth;
      lastHeight = mc.displayHeight;
      lastScale = setting;
      lastUnicode = unicode;
      int scale = Math.max(2, Gfx.guiScale());
      int index = scale <= 4 ? scale : 0;
      if (TAB[index] == null) TAB[index] = sized(BADGE, index == 0 ? 100 : index * 8);
      current = TAB[index] == null ? BADGE : TAB[index];
    }
    return current;
  }

  private static ResourceLocation sized(ResourceLocation image, int px) {
    String key = image + "@" + px;
    ResourceLocation done = SIZED.get(key);
    if (done != null) return done;
    try {
      BufferedImage source = SOURCES.get(image);
      if (source == null) {
        try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(image).getInputStream()) {
          source = ImageIO.read(in);
        }
        SOURCES.put(image, source);
      }
      if (px >= source.getWidth()) return null;
      BufferedImage current = fit(source, px);
      if (SIZED.size() > 96) SIZED.clear();
      done = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation("sapphire_sized", new DynamicTexture(current));
      SIZED.put(key, done);
      return done;
    } catch (Exception error) {
      return null;
    }
  }

  /**
   * Returns a picture resampled to a width of {@code px}, or the same one if it is not wider than that.
   */
  static BufferedImage fit(BufferedImage source, int px) {
    BufferedImage current = source;
    while (current.getWidth() >= px * 2) current = scale(current, current.getWidth() / 2, current.getHeight() / 2);
    if (current.getWidth() > px) current = scale(current, px, Math.max(1, Math.round(px * current.getHeight() / (float) current.getWidth())));
    return current;
  }

  private static BufferedImage scale(BufferedImage source, int w, int h) {
    BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.drawImage(source, 0, 0, w, h, null);
    g.dispose();
    return out;
  }
}
