package dev.sui.sapphire;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;

/**
 * Sets Sapphire's window icons in Pylon.
 */
public final class WindowIcon {
  private static final String LOGO = "/assets/sapphire/ui/logo.png";
  private static final int[] SIZES = {16, 32, 64};

  private WindowIcon() {}

  public static void apply() {
    try {
      BufferedImage logo;
      try (InputStream in = WindowIcon.class.getResourceAsStream(LOGO)) {
        if (in == null) throw new IOException("Missing " + LOGO);
        logo = ImageIO.read(in);
      }
      if (logo == null) throw new IOException("Unreadable " + LOGO);
      ByteBuffer[] icons = new ByteBuffer[SIZES.length];
      for (int i = 0; i < SIZES.length; i++) icons[i] = rgba(scaled(logo, SIZES[i]));
      org.lwjgl.opengl.Display.setIcon(icons);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("window icon", error);
    }
  }

  /**
   * Returns the image at a size.
   *
   * <p>It is halved until one more time would go below {@code size}, which keeps small icons smooth.
   */
  private static BufferedImage scaled(BufferedImage image, int size) {
    int width = image.getWidth();
    while (width / 2 >= size) {
      width /= 2;
      image = draw(image, width);
    }
    return width == size ? image : draw(image, size);
  }

  private static BufferedImage draw(BufferedImage image, int size) {
    BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE);
    Graphics2D g = out.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    g.drawImage(image, 0, 0, size, size, null);
    g.dispose();
    return out;
  }

  private static ByteBuffer rgba(BufferedImage image) {
    int size = image.getWidth();
    ByteBuffer buffer = ByteBuffer.allocateDirect(size * size * 4);
    for (int y = 0; y < size; y++)
      for (int x = 0; x < size; x++) {
        int argb = image.getRGB(x, y);
        buffer.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
      }
    buffer.flip();
    return buffer;
  }
}
