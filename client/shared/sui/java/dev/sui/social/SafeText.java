package dev.sui.social;

public final class SafeText {

  private SafeText() { }

  /**
   * Turns text into plain text the game can draw safely, with a limited length.
   *
   * <p>This removes section signs (Minecraft's formatting codes), control characters and line breaks, zero-width and
   * right-to-left override characters, private use characters and surrogates such as emoji, all but one combining mark
   * per letter, and repeated spaces.
   */
  public static String safeText(String in, int max) {
    if (in == null || in.isEmpty()) return "";
    StringBuilder out = new StringBuilder(Math.min(in.length(), max + 1));
    boolean space = true;
    // no combining mark is allowed at the start or after a space
    boolean mark = true;
    for (int i = 0; i < in.length() && out.length() < max; i++) {
      char c = in.charAt(i);
      if (c == '\u00a7' || Character.isSurrogate(c)) continue;
      int type = Character.getType(c);
      boolean blank = Character.isWhitespace(c) || Character.isSpaceChar(c) || type == Character.CONTROL
          || type == Character.FORMAT || type == Character.PRIVATE_USE || type == Character.UNASSIGNED
          || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR || c == '\ufffd';
      if (blank) {
        if (!space) out.append(' ');
        space = true;
        mark = true;
        continue;
      }
      boolean isMark = type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.COMBINING_SPACING_MARK;
      if (isMark) {
        if (mark) continue;
        mark = true;
      } else {
        mark = false;
      }
      out.append(c);
      space = false;
    }
    int end = out.length();
    while (end > 0 && out.charAt(end - 1) == ' ') end--;
    return out.substring(0, end);
  }

  /**
   * Returns a Minecraft name of up to 16 letters, digits and underscores, or "?" if it is anything else.
   */
  public static String playerName(String in) {
    return in != null && in.matches("[A-Za-z0-9_]{1,16}") ? in : "?";
  }

  /**
   * Returns the valid characters of a server address, up to 80.
   */
  public static String serverAddress(String in) {
    if (in == null) return "";
    String s = in.replaceAll("[^A-Za-z0-9._:-]", "");
    return s.length() > 80 ? s.substring(0, 80) : s;
  }

  /**
   * Returns a lowercase UUID with dashes, or an empty string.
   */
  public static String uuidOrEmpty(String in) {
    return in != null && in.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}") ? in : "";
  }
}
