package dev.sui.config;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Validates the font data of a resource pack before the game reads widths or allocates a texture.
 */
final class FontData {
  private static final int GLYPHS = 65536;
  private static final int MAX_EDGE = 4096;

  private FontData() {}

  static byte[] sizes(InputStream in) throws IOException {
    byte[] sizes = new byte[GLYPHS];
    new DataInputStream(in).readFully(sizes);
    if (in.read() != -1) return null;
    for (byte size : sizes) {
      if (((size & 255) >>> 4) > (size & 15)) return null;
    }
    return sizes;
  }

  /**
   * Reads and validates a font sheet.
   *
   * <p>Both vanilla width readers use the cell width as the row stride, so the sheet must be a 16 by 16 grid with square
   * cells.
   */
  static byte[] sheet(InputStream in, boolean ascii) throws IOException {
    byte[] buffer = new byte[8192];
    new DataInputStream(in).readFully(buffer, 0, 24);
    ByteBuffer header = ByteBuffer.wrap(buffer);
    if (header.getLong() != 0x89504E470D0A1A0AL || header.getInt() != 13 || header.getInt() != 0x49484452) return null;
    int w = header.getInt(), h = header.getInt();
    if (w < 16 || h < 16 || w > MAX_EDGE || h > MAX_EDGE || w % 16 != 0 || h % 16 != 0) return null;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    bytes.write(buffer, 0, 24);
    for (int n; (n = in.read(buffer)) != -1; ) {
      if (bytes.size() + n > 4 * w * h + 1048576) return null;
      bytes.write(buffer, 0, n);
    }
    byte[] png = bytes.toByteArray();
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
    if (image == null || (ascii && !hasLetterShapes(image))) return null;
    if (w == h) return png;
    int edge = Math.max(w, h);
    BufferedImage square = new BufferedImage(edge, edge, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = square.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      g.drawImage(image, 0, 0, edge, edge, null);
    } finally {
      g.dispose();
    }
    bytes.reset();
    ImageIO.write(square, "png", bytes);
    return bytes.toByteArray();
  }

  /**
   * Whether a sheet contains recognisable letters.
   *
   * <p>A downscaled sheet can still have a valid PNG grid after entire strokes or letters have disappeared. Capitals and
   * digits are only checked on the main text sheet, as Unicode and enchanting pages can be sparse.
   */
  private static boolean hasLetterShapes(BufferedImage image) {
    int w = image.getWidth() / 16, h = image.getHeight() / 16;
    // tiny fonts may have lookalikes such as O and 0. at normal sizes, only blank or uniform sheets are rejected
    int minimum = w < 8 || h < 8 ? 30 : 2;
    Set<Integer> shapes = new HashSet<>();
    int[] pixels = new int[w * h];
    for (int cell = '0'; cell <= 'Z'; cell++) {
      if (cell > '9' && cell < 'A') continue;
      image.getRGB(cell % 16 * w, cell / 16 * h, w, h, pixels, 0, w);
      int rows = 0, ink = 0, shape = 1;
      for (int y = 0; y < h; y++) {
        int before = ink;
        for (int x = 0; x < w; x++) {
          int visible = (pixels[y * w + x] >>> 24) > 16 ? 1 : 0;
          ink += visible;
          shape = 31 * shape + visible;
        }
        if (ink > before) rows++;
      }
      if (rows >= 3 && ink < pixels.length && shapes.add(shape) && shapes.size() >= minimum) return true;
    }
    return false;
  }
}
