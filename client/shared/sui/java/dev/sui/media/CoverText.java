package dev.sui.media;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Stores a cover in a recording as text, which is a small JPEG.
 */
public final class CoverText {
  private static final int EDGE = 52;

  private CoverText() {}

  /**
   * Returns the text of a cover, or null if it cannot be written.
   */
  static String write(BufferedImage cover) {
    BufferedImage plain = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_RGB);
    Graphics2D to = plain.createGraphics();
    to.drawImage(cover, 0, 0, null);
    to.dispose();
    ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
    try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
      if (!ImageIO.write(plain, "jpg", stream)) return null;
    } catch (IOException e) {
      return null;
    }
    return Base64.getEncoder().encodeToString(out.toByteArray());
  }

  /**
   * Returns the picture with the rounded corners of the live one, which a JPEG cannot store.
   */
  private static BufferedImage rounded(BufferedImage plain) {
    BufferedImage tile = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_ARGB);
    Graphics2D to = tile.createGraphics();
    to.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    to.fillRoundRect(0, 0, EDGE, EDGE, 10, 10);
    to.setComposite(AlphaComposite.SrcIn);
    to.drawImage(plain, 0, 0, null);
    to.dispose();
    return tile;
  }

  /**
   * Returns the cover of a text, or null if it is not valid, as it comes from a file.
   */
  public static BufferedImage read(String text) {
    if (text == null) return null;
    ImageReader reader = ImageIO.getImageReadersByFormatName("jpeg").next();
    try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(text)))) {
      reader.setInput(in, true, true);
      return reader.getWidth(0) == EDGE && reader.getHeight(0) == EDGE ? rounded(reader.read(0)) : null;
    } catch (IOException | RuntimeException damaged) {
      return null;
    } finally {
      reader.dispose();
    }
  }
}
