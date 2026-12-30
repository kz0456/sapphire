package dev.replay.ui.kit;

import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * A line of text being typed.
 *
 * <p>Drawn by {@link Ui#field}.
 */
public final class TextBox {
  public interface Changed {
    void to(String text);
  }

  private String text = "";
  private final int max;
  int caret, anchor;

  /**
   * The text when the box was focused, which Escape restores.
   */
  private String before = "";
  long touched;
  public String placeholder = "";

  /**
   * Invoked after every key, and when the text is confirmed or restored.
   */
  public Changed typing, commit;
  public Runnable cancel;

  /**
   * The characters which are allowed, or null for all.
   */
  public String only;
  public boolean lines;

  /**
   * Whether Escape keeps what was typed, for text whose effect is visible while typing.
   */
  public boolean keeps;

  public TextBox(int max) {
    this.max = max;
  }

  public TextBox placeholder(String words) {
    placeholder = words;
    return this;
  }

  public String text() {
    return text;
  }

  public void text(String value) {
    text = value == null ? "" : value.length() > max ? value.substring(0, max) : value;
    caret = anchor = text.length();
  }

  void focused() {
    before = text;
    touched = System.nanoTime();
  }

  public void selectAll() {
    anchor = 0;
    caret = text.length();
  }

  int from() {
    return Math.min(caret, anchor);
  }

  int to() {
    return Math.max(caret, anchor);
  }

  private void insert(String typed) {
    StringBuilder clean = new StringBuilder();
    for (char c : typed.toCharArray()) {
      boolean fits = c >= ' ' && c != 127 && c != '\u00A7' || c == '\n' && lines;
      if (fits && (only == null || only.indexOf(c) >= 0)) clean.append(c);
    }
    int room = max - (text.length() - (to() - from()));
    if (clean.length() > room) clean.setLength(Math.max(0, room));
    int at = from() + clean.length();
    text = text.substring(0, from()) + clean + text.substring(to());
    caret = anchor = at;
    if (typing != null) typing.to(text);
  }

  private int word(int from, int step) {
    int i = from;
    while (i + Math.min(step, 0) >= 0 && i + Math.min(step, 0) < text.length() && text.charAt(i + Math.min(step, 0)) == ' ') i += step;
    while (i + Math.min(step, 0) >= 0 && i + Math.min(step, 0) < text.length() && text.charAt(i + Math.min(step, 0)) != ' ') i += step;
    return Math.max(0, Math.min(text.length(), i));
  }

  private void move(int to, boolean select) {
    caret = Math.max(0, Math.min(text.length(), to));
    if (!select) anchor = caret;
  }

  /**
   * Handle a key.
   *
   * @return Whether Enter or Escape ended the input.
   */
  public boolean key(char typed, int key, boolean ctrl, boolean shift) {
    touched = System.nanoTime();
    if (key == Keyboard.KEY_ESCAPE && !keeps) {
      if (!text.equals(before)) {
        text(before);
        if (typing != null) typing.to(text);
      }
      if (cancel != null) cancel.run();
      return true;
    }
    if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_ESCAPE) {
      if (lines && shift && key != Keyboard.KEY_ESCAPE) {
        insert("\n");
        return false;
      }
      done();
      return true;
    }
    if (ctrl) {
      if (key == Keyboard.KEY_A) selectAll();
      else if ((key == Keyboard.KEY_C || key == Keyboard.KEY_X) && from() != to()) {
        GuiScreen.setClipboardString(text.substring(from(), to()));
        if (key == Keyboard.KEY_X) insert("");
      } else if (key == Keyboard.KEY_V) insert(GuiScreen.getClipboardString().replace("\r", "").replace("\n", lines ? "\n" : " "));
      else if (key == Keyboard.KEY_LEFT) move(word(caret, -1), shift);
      else if (key == Keyboard.KEY_RIGHT) move(word(caret, 1), shift);
      else if (key == Keyboard.KEY_BACK) {
        if (from() == to()) anchor = word(caret, -1);
        insert("");
      }
      return false;
    }
    if (key == Keyboard.KEY_BACK || key == Keyboard.KEY_DELETE) {
      if (from() == to()) anchor = Math.max(0, Math.min(text.length(), caret + (key == Keyboard.KEY_BACK ? -1 : 1)));
      if (from() != to()) insert("");
    } else if (key == Keyboard.KEY_LEFT) move(from() != to() && !shift ? from() : caret - 1, shift);
    else if (key == Keyboard.KEY_RIGHT) move(from() != to() && !shift ? to() : caret + 1, shift);
    else if (key == Keyboard.KEY_HOME) move(0, shift);
    else if (key == Keyboard.KEY_END) move(text.length(), shift);
    else if (typed >= ' ' && typed != 127) insert(String.valueOf(typed));
    return false;
  }

  /**
   * Invoked for Enter or a click somewhere else.
   */
  void done() {
    before = text;
    if (commit != null) commit.to(text);
  }
}
