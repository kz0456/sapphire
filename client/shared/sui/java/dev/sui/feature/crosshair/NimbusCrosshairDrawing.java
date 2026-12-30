package dev.sui.feature.crosshair;

import java.util.Base64;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads the pixel mask stored in an LCCH crosshair profile.
 */
final class NimbusCrosshairDrawing {
  private static final int[] CANVAS_SIDES = {7, 15, 31, 63};
  private static final int MAX_CODE_LENGTH = 4096;
  private static final int MAX_APPEARANCE_BYTES = 512;

  private NimbusCrosshairDrawing() {}

  static CrosshairArt.Picture decode(String code) {
    if (code == null || code.length() > MAX_CODE_LENGTH) return null;
    String[] parts = code.trim().split("-", 3);
    if (parts.length != 3 || !"LCCH".equals(parts[0])) return null;
    try {
      int drawingSide = Integer.parseInt(parts[1]);
      int canvasSide = canvasSide(drawingSide);
      if (canvasSide == 0) return null;
      String payload = parts[2];
      boolean compressed = payload.endsWith("#");
      if (compressed) payload = payload.substring(0, payload.length() - 1);
      byte[] data = Base64.getDecoder().decode(payload);
      int bytes = (drawingSide * drawingSide + 7) / 8;
      if (compressed) data = inflateMask(data, bytes);
      if (data == null || data.length < bytes) return null;
      int[] pixels = new int[canvasSide * canvasSide];
      int left = (canvasSide - drawingSide) / 2;
      for (int y = 0; y < drawingSide; y++) {
        for (int x = 0; x < drawingSide; x++) {
          int bit = y * drawingSide + x;
          if ((data[bit / 8] & (1 << (bit % 8))) != 0) pixels[(y + left) * canvasSide + x + left] = 0xFFFFFFFF;
        }
      }
      return new CrosshairArt.Picture(canvasSide, pixels);
    } catch (IllegalArgumentException | DataFormatException invalid) {
      return null;
    }
  }

  /**
   * Inflates the pixel mask. Clipboard exports may append appearance options after it.
   */
  private static byte[] inflateMask(byte[] data, int bytes) throws DataFormatException {
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(data);
      byte[] contents = new byte[bytes + MAX_APPEARANCE_BYTES];
      int length = inflater.inflate(contents);
      return length >= bytes && inflater.finished() && inflater.getRemaining() == 0 ? contents : null;
    } finally {
      inflater.end();
    }
  }

  private static int canvasSide(int drawingSide) {
    if (drawingSide < 1) return 0;
    for (int side : CANVAS_SIDES) if (drawingSide <= side) return side;
    return 0;
  }
}
