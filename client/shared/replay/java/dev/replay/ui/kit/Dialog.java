package dev.replay.ui.kit;

import dev.sapphire.text.T;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Keyboard;

/**
 * A question in the middle of the screen.
 *
 * <p>Escape or a click beside it is the harmless answer.
 */
public class Dialog {
  private static final class Answer {
    String label;
    int style;
    Runnable action;
    boolean stays;
  }

  protected final ClipsScreen screen;
  protected final String title;
  protected String body;
  private final List<Answer> answers = new ArrayList<>();
  public TextBox box;
  public Runnable onCancel;
  long openedAt, closedAt;
  protected float wide = 252;

  public Dialog(ClipsScreen screen, String title, String body) {
    this.screen = screen;
    this.title = title;
    this.body = body;
  }

  /**
   * Add an answer.
   *
   * <p>The last one added is the main one at the right, which Enter picks unless it is dangerous.
   */
  public Dialog answer(String label, int style, Runnable action) {
    Answer answer = new Answer();
    answer.label = label;
    answer.style = style;
    answer.action = action;
    answers.add(answer);
    return this;
  }

  /**
   * Keep this dialog open after an answer. It normally closes before the action.
   */
  public Dialog stay() {
    answers.get(answers.size() - 1).stays = true;
    return this;
  }

  public Dialog input(TextBox field) {
    box = field;
    return this;
  }

  public Dialog wide(float width) {
    wide = width;
    return this;
  }

  protected float extra(Ui ui) {
    return box == null ? 0 : 29;
  }

  protected void drawExtra(Ui ui, float x, float y, float w) {
    if (box != null) ui.field(box, x, y, w, 21, null);
  }

  void draw(Ui ui, float arrive) {
    float dw = Math.min(wide, ui.w - 24), in = dw - 28;
    float textHeight = body.isEmpty() ? 0 : ui.wrap(body, in, 10).size() * (T.dense() ? 14.5F : 13.5F), extra = extra(ui);
    float dh = 34 + textHeight + (textHeight > 0 ? 10 : 0) + extra + 32;
    float x = ui.snap((ui.w - dw) / 2), y = ui.snap((ui.h - dh) / 2 + (1 - arrive) * 6);
    ui.rect(0, 0, ui.w, ui.h, 0x8C08090C);
    ui.zone(this, 0, 0, ui.w, ui.h).click(this::cancel).wheel(n -> { });
    ui.block(Ui.key(this, "panel"), x, y, dw, dh);
    ui.fill(x, y, dw, dh, 10, Look.MODAL);
    ui.outline(x, y, dw, dh, 10, 0x24FFFFFF);
    ui.text(ui.trim("§l" + title, in, 11), x + 14, y + 19, 11, -1);
    float at = y + 32;
    if (textHeight > 0) at += ui.paragraph(body, x + 14, at, in, 10, Look.MUTED) + 10;
    drawExtra(ui, x + 14, at, in);
    float right = x + dw - 14, top = y + dh - 32;
    for (int i = answers.size() - 1; i >= 0; i--) {
      Answer answer = answers.get(i);
      float bw = Math.max(58, ui.buttonWidth(answer.label, null));
      right -= bw;
      ui.button(answer, answer.label, null, right, top, bw, 20, answer.style, enabled(), () -> run(answer));
      right -= 6;
    }
  }

  protected boolean enabled() {
    return true;
  }

  private void run(Answer answer) {
    if (!answer.stays) screen.closeDialog();
    if (answer.action != null) answer.action.run();
  }

  public void cancel() {
    screen.closeDialog();
    if (onCancel != null) onCancel.run();
  }

  /**
   * Press the main answer.
   */
  public void accept() {
    if (!answers.isEmpty() && enabled()) run(answers.get(answers.size() - 1));
  }

  void key(int key) {
    if (key == Keyboard.KEY_ESCAPE) cancel();
    else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && !answers.isEmpty()
        && answers.get(answers.size() - 1).style != Ui.DANGEROUS) accept();
  }
}
