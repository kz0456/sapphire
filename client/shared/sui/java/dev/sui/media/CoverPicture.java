package dev.sui.media;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Turns a cover into the small rounded picture the media player shows.
 */
final class CoverPicture {
  static final int LIMIT = 4 * 1024 * 1024;
  private static final int EDGE = 52;

  private CoverPicture() {}

  static BufferedImage decode(byte[] bytes) throws IOException {
    if (bytes.length < 8 || bytes.length > LIMIT) return null;
    String format;
    if (bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') format = "png";
    else if (bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8 && bytes[2] == (byte) 0xff) format = "jpeg";
    else return null;
    Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format);
    if (!readers.hasNext()) return null;
    ImageReader reader = readers.next();
    try (MemoryCacheImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
      reader.setInput(in, true, true);
      int width = reader.getWidth(0), height = reader.getHeight(0);
      if (width <= 0 || height <= 0 || width > 2048 || height > 2048) return null;
      int edge = Math.min(width, height);
      ImageReadParam options = reader.getDefaultReadParam();
      options.setSourceRegion(new java.awt.Rectangle((width - edge) / 2, (height - edge) / 2, edge, edge));
      int step = Math.max(1, edge / EDGE);
      options.setSourceSubsampling(step, step, 0, 0);
      BufferedImage sampled = reader.read(0, options);
      BufferedImage tile = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = tile.createGraphics();
      try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.fillRoundRect(0, 0, EDGE, EDGE, 10, 10);
        g.setComposite(java.awt.AlphaComposite.SrcIn);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(sampled, 0, 0, EDGE, EDGE, null);
      } finally {
        g.dispose();
      }
      return tile;
    } finally {
      reader.dispose();
    }
  }
}
