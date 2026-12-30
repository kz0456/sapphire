package dev.replay.render;

/**
 * The mouse pointer over a replayed screen.
 */
public final class Cursor {
  public static final int SIZE = 32;
  private static final String[] ROWS = {
      "#", "##", "#.#", "#..#", "#...#", "#....#", "#.....#", "#......#", "#.......#", "#........#", "#.........#",
      "#......#####", "#...#..#", "#..##..#", "#.#  #..#", "##   #..#", "#     #..#", "      #..#", "       ##"};

  private Cursor() {}

  public static int[] pixels() {
    int[] argb = new int[SIZE * SIZE];
    for (int y = 0; y < ROWS.length; y++) {
      for (int x = 0; x < ROWS[y].length(); x++) {
        char dot = ROWS[y].charAt(x);
        if (dot != ' ') argb[y * SIZE + x] = dot == '#' ? 0xFF000000 : 0xFFFFFFFF;
      }
    }
    return argb;
  }
}
