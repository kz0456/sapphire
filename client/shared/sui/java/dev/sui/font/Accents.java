package dev.sui.font;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.text.Normalizer;

/**
 * Creates letters the game's font sheet has no picture of from those it has.
 *
 * <p>These are Polish letters, and the accented capitals French and Spanish use. The game would take them from its thin
 * unicode font, in the middle of a word. They are made from the pack's own sheet, so they fit every pack.
 */
public final class Accents {
  private static final String LETTERS = "ĄąĆćĘęŁłŃńŚśŹźŻżÀÁÂÈÊËÌÍÎÏÒÓÔÕÙÚÛâêîôû";

  /**
   * The letters with a place of their own on the sheet, in its order. Old packs leave the place empty.
   */
  private static final String ON_SHEET = "ÀÁÂÈÊËÍÓÔÕÚ";

  /**
   * Capitals that would look like their small letter if they were as low as the sheet's É. These reach one unit above
   * the line.
   */
  private static final String TALL = "ĆŃŚŹŻâêîôû";

  /**
   * Letters which are on the sheet, but with the hat grown into the letter, so that ô reads as an 8. They are created
   * anew where this is the case.
   */
  private static final String HATS = "âêîôû";
  private static final int[] HATS_AT = {3, 8, 12, 19, 22};
  private static final int COLUMNS = 8, HIGH = 128;

  /**
   * The index of a letter in {@code LETTERS} plus one, by character code. This is 0 for other characters.
   */
  private static final byte[] INDEX = new byte[0x180];

  static {
    for (int i = 0; i < LETTERS.length(); i++) INDEX[LETTERS.charAt(i)] = (byte) (i + 1);
  }

  /**
   * The created letters, eight in a row.
   *
   * <p>Each has a place two units larger than a letter of the sheet and is one unit down in it.
   */
  public final BufferedImage image;
  private final int[] advance = new int[LETTERS.length()];
  private final int cell, place;

  public Accents(BufferedImage sheet) {
    sheet = small(sheet);
    cell = sheet.getWidth() / 16;
    place = cell / 8 * 10;
    int rows = (LETTERS.length() + COLUMNS - 1) / COLUMNS;
    image = new BufferedImage(COLUMNS * place, rows * place, BufferedImage.TYPE_INT_ARGB);
    if (cell < 8 || cell % 8 != 0 || sheet.getHeight() != sheet.getWidth()) return;
    for (int i = 0; i < LETTERS.length(); i++) {
      char c = LETTERS.charAt(i);
      int own = ON_SHEET.indexOf(c);
      if (own >= 0 && box(glyph(sheet, own)) != null) continue;
      int hat = HATS.indexOf(c);
      if (hat >= 0 && (cell != 8 || !joined(glyph(sheet, HIGH + HATS_AT[hat])))) continue;
      BufferedImage made = make(sheet, c);
      int[] ink = made == null ? null : box(made);
      if (ink == null) continue;
      BufferedImage set = blank();
      copy(made, set, 0, TALL.indexOf(c) < 0 ? cell / 8 : 0);
      image.getRaster().setRect(i % COLUMNS * place, i / COLUMNS * place, set.getRaster());
      // the ogonek may stick out under the next letter, the way a cedilla does
      advance[i] = (int) (0.5 + ink[2] * 8f / cell) + 1;
    }
  }

  /**
   * Whether this is one of the created letters.
   */
  public boolean has(char c) {
    return c < INDEX.length && INDEX[c] != 0 && advance[INDEX[c] - 1] != 0;
  }

  /**
   * Returns the number of units from this letter to the next.
   */
  public int advance(char c) {
    return advance[INDEX[c] - 1];
  }

  public float u(char c) {
    return (INDEX[c] - 1) % COLUMNS * place / (float) image.getWidth();
  }

  public float v(char c) {
    return (INDEX[c] - 1) / COLUMNS * place / (float) image.getHeight();
  }

  /**
   * Returns the part of the picture covering the nine units a letter can fill across and the ten from one above it
   * down.
   */
  public float wide() {
    return 9f * cell / 8 / image.getWidth();
  }

  public float high() {
    return place / (float) image.getHeight();
  }

  private BufferedImage make(BufferedImage sheet, char c) {
    int unit = cell / 8;
    if (c == 'ł' || c == 'Ł') return crossed(glyph(sheet, c == 'ł' ? 'l' : 'L'), c == 'Ł', unit);
    String apart = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
    char plain = apart.charAt(0), sign = apart.charAt(1);
    BufferedImage letter = glyph(sheet, plain);
    int[] ink = box(letter);
    if (ink == null) return null;
    BufferedImage out = blank();
    if (sign == '\u0328') {
      copy(letter, out, 0, 0);
      return ogonek(out, ink, unit, Character.isUpperCase(plain));
    }
    if (HATS.indexOf(c) >= 0) {
      if (plain == 'i') clear(letter, 0, 0, cell, 2);
      BufferedImage hat = glyph(sheet, '^').getSubimage(0, 0, cell, 2);
      int[] hatInk = box(hat);
      if (hatInk == null) return null;
      int by = (ink[0] + ink[2] - hatInk[0] - hatInk[2]) / 2;
      copy(letter, out, Math.max(0, -hatInk[0] - by), 1);
      copy(hat, out, Math.max(by, -hatInk[0]), 0);
      return out;
    }
    boolean capital = Character.isUpperCase(plain), tall = TALL.indexOf(c) >= 0;
    BufferedImage model = capital && unit == 1 && sign == '\u0302' ? glyph(sheet, '^') : glyph(sheet, sign == '\u0301' ? HIGH + 34 : sign == '\u0300' ? HIGH + 21 : sign == '\u0302' ? HIGH + 19
        : sign == '\u0308' ? HIGH + 20 : sign == '\u0303' ? HIGH + 36 : 'i');
    BufferedImage under = glyph(sheet, sign == '\u0303' ? 'n' : sign == '\u0307' ? 'i' : 'o');
    int[] modelInk = box(under), mark = mark(model);
    if (modelInk == null || mark == null) return null;
    int top = mark[1];
    if (capital && unit == 1) letter = tall ? shorter(letter, plain) : low(letter, plain);
    if (capital && unit > 1) {
      top = 0;
      letter = low(letter, mark[3] - mark[1] + unit / 2, tall ? unit : 0);
      ink = box(letter);
    }
    // place the sign relative to its letter the way it is on the pack's own letter
    float shift = sign == '\u0307' ? (ink[0] + ink[2]) / 2f - (mark[0] + mark[2]) / 2f
        : (ink[0] + ink[2]) / 2f - (modelInk[0] + modelInk[2]) / 2f;
    int by = (int) Math.floor(shift / unit) * unit, room = Math.max(0, -(mark[0] + by));
    copy(letter, out, room, 0);
    BufferedImage above = model.getSubimage(0, mark[1], cell, mark[3] - mark[1]);
    copy(above, out, by + room, top);
    return out;
  }

  /**
   * Draws an ogonek two units under the letter, down from its last stem and then to the right.
   */
  private static BufferedImage ogonek(BufferedImage out, int[] ink, int unit, boolean capital) {
    int x = ink[2] - unit * (capital ? 1 : 2);
    if (unit > 1) {
      Graphics2D pen = smooth(out, unit * 0.7f);
      pen.draw(new java.awt.geom.QuadCurve2D.Float(x + unit / 2f, ink[3] - unit / 4f, x - unit / 2f, ink[3] + unit * 1.6f,
          x + unit * 1.5f, ink[3] + unit * 1.2f));
      pen.dispose();
      return out;
    }
    fill(out, x, ink[3], unit, unit);
    fill(out, x + unit, ink[3] + unit, unit, unit);
    return out;
  }

  private static Graphics2D smooth(BufferedImage image, float thick) {
    Graphics2D pen = image.createGraphics();
    pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    pen.setColor(java.awt.Color.WHITE);
    pen.setStroke(new java.awt.BasicStroke(thick, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER));
    return pen;
  }

  /**
   * Draws a stroke through the stem of an L. The letter is moved one unit further in, so the stroke has room on the
   * left.
   */
  private BufferedImage crossed(BufferedImage letter, boolean capital, int unit) {
    int[] ink = box(letter);
    if (ink == null) return null;
    BufferedImage out = blank();
    copy(letter, out, unit, 0);
    if (capital) clear(out, ink[2], ink[1], unit, ink[3] - ink[1]);
    int stem = 0, middle = (ink[1] + ink[3]) / 2;
    while (ink[0] + stem < ink[2] && letter.getRGB(ink[0] + stem, middle) >>> 24 > 127) stem++;
    int left = ink[0] + unit, thick = Math.max(unit, stem);
    if (unit == 1) {
      int stroke = 2;
      if (!capital) {
        // use a straight stem with a low stroke. the sheet's l has a tail, and with one it reads as a t.
        stroke = 3;
        clear(out, left + stem, 0, cell - left - stem, cell);
        fill(out, left, ink[1], stem, ink[3] - ink[1]);
      }
      fill(out, left + stem, stroke, 1, 1);
      fill(out, left - 1, stroke + 1, 1, 1);
      return out;
    }
    Graphics2D pen = smooth(out, thick * 0.8f);
    pen.drawLine(left - unit, middle + unit / 2, left + stem + unit, middle - unit * 3 / 2);
    pen.dispose();
    return out;
  }

  /**
   * Returns a capital in five units instead of seven, like the sheet's own É.
   */
  private BufferedImage low(BufferedImage letter, char c) {
    BufferedImage out = blank();
    int[] rows = c == 'Z' ? new int[] {0, 2, 3, 4, 6} : c == 'C' ? new int[] {0, 1, 2, 5, 6} : new int[] {0, 1, 2, 3, 6};
    for (int y = 0; y < 5; y++) copy(letter.getSubimage(0, rows[y], cell, 1), out, 0, y + 2);
    return out;
  }

  /**
   * Returns a capital in six units, one unit down. The row that is missed least is removed.
   */
  private BufferedImage shorter(BufferedImage letter, char c) {
    int without = c == 'Z' ? 1 : c == 'S' ? 4 : c == 'C' ? 3 : 5;
    BufferedImage out = blank();
    for (int y = 0; y < 6; y++) copy(letter.getSubimage(0, y < without ? y : y + 1, cell, 1), out, 0, y + 2);
    return out;
  }

  /**
   * Returns a capital of a finer sheet, made smaller by what the sign above it takes and moved down by the same amount.
   */
  private BufferedImage low(BufferedImage letter, int top, int down) {
    int[] ink = box(letter);
    if (top <= ink[1] + down || top >= ink[3]) {
      if (down == 0) return letter;
      top = ink[1] + down;
    }
    float tall = (ink[3] + down - top) / (float) (ink[3] - ink[1]);
    int wide = Math.round((ink[2] - ink[0]) * (1 + tall) / 2);
    BufferedImage out = blank();
    Graphics2D pen = out.createGraphics();
    pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    pen.drawImage(letter, ink[0], top, ink[0] + wide, ink[3] + down, ink[0], ink[1], ink[2], ink[3], null);
    pen.dispose();
    return out;
  }

  /**
   * Returns the sign over a small letter. This is everything above the first empty row, or the top two units.
   */
  private int[] mark(BufferedImage letter) {
    int[] ink = box(letter);
    if (ink == null) return null;
    int end = ink[1];
    while (end < ink[3] && !empty(letter, end)) end++;
    if (end == ink[3] || end > (cell == 8 ? 2 : cell / 2)) end = Math.max(ink[1] + 1, cell / 4);
    int[] mark = box(letter.getSubimage(0, 0, cell, end));
    return mark == null ? null : new int[] {mark[0], ink[1], mark[2], end};
  }

  /**
   * Returns the sheet in its own pixels, as many packs only enlarge the game's.
   */
  private static BufferedImage small(BufferedImage sheet) {
    int unit = sheet.getWidth() / 128;
    if (unit < 2 || sheet.getWidth() % 128 != 0 || sheet.getHeight() != sheet.getWidth()) return sheet;
    BufferedImage out = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < sheet.getHeight(); y++) {
      for (int x = 0; x < sheet.getWidth(); x++) {
        int color = sheet.getRGB(x, y);
        if (x % unit == 0 && y % unit == 0) out.setRGB(x / unit, y / unit, color);
        else if (color >>> 24 != out.getRGB(x / unit, y / unit) >>> 24) return sheet;
      }
    }
    return out;
  }

  private BufferedImage blank() {
    return new BufferedImage(place, place, BufferedImage.TYPE_INT_ARGB);
  }

  private BufferedImage glyph(BufferedImage sheet, int index) {
    BufferedImage out = new BufferedImage(cell, cell, BufferedImage.TYPE_INT_ARGB);
    copy(sheet.getSubimage(index % 16 * cell, index / 16 * cell, cell, cell), out, 0, 0);
    return out;
  }

  private static void copy(BufferedImage from, BufferedImage to, int x, int y) {
    for (int j = 0; j < from.getHeight(); j++) {
      for (int i = 0; i < from.getWidth(); i++) {
        int color = from.getRGB(i, j), atX = x + i, atY = y + j;
        if (color >>> 24 != 0 && atX >= 0 && atY >= 0 && atX < to.getWidth() && atY < to.getHeight()) to.setRGB(atX, atY, color);
      }
    }
  }

  private static void fill(BufferedImage image, int x, int y, int w, int h) {
    for (int j = y; j < Math.min(y + h, image.getHeight()); j++) {
      for (int i = x; i < Math.min(x + w, image.getWidth()); i++) image.setRGB(i, j, 0xFFFFFFFF);
    }
  }

  private static void clear(BufferedImage image, int x, int y, int w, int h) {
    for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) image.setRGB(i, j, 0);
  }

  private static boolean empty(BufferedImage image, int y) {
    for (int x = 0; x < image.getWidth(); x++) if (image.getRGB(x, y) >>> 24 != 0) return false;
    return true;
  }

  /**
   * Whether there is no empty row between the first and the last one that is drawn.
   */
  private static boolean joined(BufferedImage image) {
    int[] ink = box(image);
    if (ink == null) return false;
    for (int y = ink[1]; y < ink[3]; y++) if (empty(image, y)) return false;
    return true;
  }

  /**
   * Returns the left, top, right and bottom of what is drawn, or null when there is nothing. The last two are
   * exclusive.
   */
  private static int[] box(BufferedImage image) {
    int left = image.getWidth(), top = image.getHeight(), right = 0, bottom = 0;
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        if (image.getRGB(x, y) >>> 24 == 0) continue;
        left = Math.min(left, x);
        top = Math.min(top, y);
        right = Math.max(right, x + 1);
        bottom = Math.max(bottom, y + 1);
      }
    }
    return right == 0 ? null : new int[] {left, top, right, bottom};
  }
}
