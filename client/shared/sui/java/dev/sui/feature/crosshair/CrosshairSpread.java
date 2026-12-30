package dev.sui.feature.crosshair;

/**
 * Calculates where the pieces of a crosshair picture go while a bow is drawn. Nothing is drawn here.
 *
 * <p>"Arms" cuts the picture into the four arms and the middle. Each arm moves straight out along its own line and the
 * middle grows by half as much, quickly at first and slower as the bow fills.
 *
 * <p>"Corners" cuts it into four quarters that move out diagonally at a steady pace.
 */
final class CrosshairSpread {
  static final String ARMS = "Arms", CORNERS = "Corners";
  static final String[] STYLES = {ARMS, CORNERS};

  /**
   * The scale of the middle of an arms crosshair while it is apart, relative to its cells.
   */
  private static final float MIDDLE = 1.15F;

  private CrosshairSpread() {}

  /**
   * Returns how far the pieces have moved out, in screen pixels.
   *
   * @param charge How far the bow is drawn, from 0 (just raised) to 1 (fully drawn).
   */
  static float distance(boolean arms, float cells, float cell, float charge) {
    if (arms) return cells * cell * (1F - charge * charge);
    return cells * cell * (1F - charge) * 0.70710677F;
  }

  /**
   * Returns half the side of the middle block in screen pixels.
   *
   * <p>Lines are an odd number of cells wide around the middle cell.
   */
  static float core(int lineWidth, float cell) {
    return (2 * (Math.max(0, lineWidth) / 2) + 1) * cell / 2F;
  }

  /**
   * Returns the pieces of the picture as {left, top, right, bottom, u0, v0, u1, v1}.
   *
   * <p>The first four are where the piece goes, in pixels from the picture's own top-left corner. The others are which
   * part of the picture it shows, from 0 to 1.
   *
   * @param side The size of the picture.
   * @param cx The horizontal center of the crosshair inside the picture.
   * @param cy The vertical center of the crosshair inside the picture.
   */
  static float[][] pieces(boolean arms, float side, float cx, float cy, float core, float apart) {
    if (!arms) {
      float u = cx / side, v = cy / side;
      return new float[][] {
          {-apart, -apart, cx - apart, cy - apart, 0F, 0F, u, v},
          {cx + apart, -apart, side + apart, cy - apart, u, 0F, 1F, v},
          {-apart, cy + apart, cx - apart, side + apart, 0F, v, u, 1F},
          {cx + apart, cy + apart, side + apart, side + apart, u, v, 1F, 1F}};
    }
    float l = cx - core, r = cx + core, t = cy - core, b = cy + core;
    float ul = l / side, ur = r / side, vt = t / side, vb = b / side;
    float half = core * MIDDLE + apart / 4F;
    return new float[][] {
        {-apart, 0F, l - apart, side, 0F, 0F, ul, 1F},
        {r + apart, 0F, side + apart, side, ur, 0F, 1F, 1F},
        {l, -apart, r, t - apart, ul, 0F, ur, vt},
        {l, b + apart, r, side + apart, ul, vb, ur, 1F},
        {cx - half, cy - half, cx + half, cy + half, ul, vt, ur, vb}};
  }
}
