package dev.sui.sapphire;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;

/**
 * Sets Sapphire's window icons in Pylon.
 */
public final class WindowIcon {
  private static final String LOGO = "/assets/sapphire/ui/logo.png";
  private static final int[] SIZES = {16, 32, 64}, DIALOG_SIZES = {16, 20, 24, 32, 48};

  private WindowIcon() {}

  public static void apply() {
    try {
      BufferedImage logo = logo();
      ByteBuffer[] icons = new ByteBuffer[SIZES.length];
      for (int i = 0; i < SIZES.length; i++) icons[i] = rgba(scaled(logo, SIZES[i]));
      org.lwjgl.opengl.Display.setIcon(icons);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("window icon", error);
    }
  }

  private static BufferedImage logo() throws IOException {
    try (InputStream in = WindowIcon.class.getResourceAsStream(LOGO)) {
      if (in == null) throw new IOException("Missing " + LOGO);
      BufferedImage logo = ImageIO.read(in);
      if (logo == null) throw new IOException("Unreadable " + LOGO);
      return logo;
    }
  }

  /**
   * Returns the logo as an .ico file, with a PNG for each size a title bar can have.
   */
  static byte[] ico() throws IOException {
    BufferedImage logo = logo();
    int count = DIALOG_SIZES.length, at = 6 + 16 * count;
    ByteBuffer head = ByteBuffer.allocate(at).order(ByteOrder.LITTLE_ENDIAN);
    head.putShort((short) 0).putShort((short) 1).putShort((short) count);
    ByteArrayOutputStream pictures = new ByteArrayOutputStream();
    for (int size : DIALOG_SIZES) {
      int before = pictures.size();
      ImageIO.write(scaled(logo, size), "png", pictures);
      head.put((byte) size).put((byte) size).putShort((short) 0).putShort((short) 1).putShort((short) 32);
      head.putInt(pictures.size() - before).putInt(at + before);
    }
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(head.array());
    pictures.writeTo(out);
    return out.toByteArray();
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
