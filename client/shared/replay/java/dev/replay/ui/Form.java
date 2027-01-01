package dev.replay.ui;

import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Scroll;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.replay.ui.kit.Zone;
import java.util.HashMap;
import java.util.Map;

/**
 * The rows of settings in a side panel, which scroll if they do not fit.
 */
final class Form {
  interface Number {
    /**
     * Invoked with a new value.
     *
     * @param done Whether it was typed or a drag ended.
     */
    void to(double value, boolean done);
  }

  private final Scroll scroll = new Scroll();
  private final Map<Object, TextBox> boxes = new HashMap<>();
  Ui ui;

  /**
   * The place of the next row. {@code x} and {@code w} leave out the margin.
   */
  float x, y, w;
  private float top, height, content;

  void begin(Ui ui, float px, float py, float pw, float ph) {
    this.ui = ui;
    top = py;
    height = ph;
    x = px + 12;
    w = pw - 24;
    ui.zone(this, px, py, pw, ph).wheel(n -> scroll.by(-n * 42));
    scroll.step(ui, content, ph);
    ui.clip(px, py, pw, ph);
    y = py + 8 - scroll.at;
  }

  void end() {
    content = y + 10 + scroll.at - top;
    ui.unclip();
    ui.edges(scroll, x - 11, top, w + 22, height, Look.PANEL);
    ui.scrollbar(scroll, x + w + 6, top + 4, height - 8, content);
  }

  void toTop() {
    scroll.jump(0);
  }

  void gap(float units) {
    y += units;
  }

  /**
   * Returns an ID that is unique to this form.
   *
   * <p>"back" in here is not the button at the top.
   */
  private static Object own(Object id) {
    return Ui.key("form", id);
  }

  private Zone place(Object id, float h) {
    return ui.zone(Ui.key(own(id), "row"), x, y, w, h);
  }

  void head(String text) {
    y += 9;
    ui.rect(x, y, w, ui.px, 0x1CFFFFFF);
    y += 9;
    ui.text("§l" + text, x, y + 5, 10, Look.HEADING);
    y += 17;
  }

  void note(String text) {
    y += ui.paragraph(text, x, y, w, 9.5F, Look.DIM) + 6;
  }

  /**
   * Add a label with its value at the right.
   *
   * @param tip An explanation of the setting.
   */
  private void label(Object id, String text, String value, String tip) {
    if (tip != null) place(id, 14).tip(tip);
    float vw = value == null ? 0 : ui.digitsWidth(value, 10);
    ui.text(ui.trim(text, w - vw - 8), x, y + 7, Look.MUTED);
    if (value != null) ui.digits(value, x + w - vw, y + 7, 10, Look.TEXT);
    y += 15;
  }

  /**
   * Add the name of what follows.
   */
  void name(String text) {
    label(null, text, null, null);
  }

  void choice(Object id, String text, String[] labels, int chosen, String tip, Ui.Pick pick) {
    choice(id, text, labels, chosen, null, tip, pick);
  }

  /**
   * Add choices, of which some cannot be chosen.
   *
   * @param why Why each choice has no effect right now, or null if it has one.
   */
  void choice(Object id, String text, String[] labels, int chosen, String[] why, String tip, Ui.Pick pick) {
    if (text != null) label(id, text, null, tip);
    ui.segments(own(id), labels, chosen, why, x, y, w, 19, pick);
    y += 26;
  }

  private final Map<Object, Float> heights = new HashMap<>();
  private Object card, shown;
  private float cardTop, cardFade, cardTurn;
  private boolean cardAlive;
  private long shownAt;

  /**
   * Add the line of a part that opens in place, and begin with its rows.
   *
   * @param value What the part is set to.
   * @param on Whether the part changes the picture, which colors its value.
   * @return Whether its rows are visible, in which case {@link #endCard} has to follow.
   */
  boolean card(Object id, String name, String value, boolean on, boolean open, Runnable flip) {
    Object own = own(Ui.key("card", id)), row = Ui.key(own, "row");
    float t = ui.hot(row), turn = ui.ease(own, 4, open ? 1 : 0, Look.GLIDE), cy = y + 13.5F;
    place(Ui.key("card", id), 27).click(() -> {
      dev.sui.sapphire.Gfx.click();
      flip.run();
      shown = open ? null : id;
      shownAt = ui.now;
    });
    float nw = ui.width(name);
    ui.text(name, x, cy, Look.mix(Look.SOFT, -1, t));
    ui.arrow(x + w - 4, cy, turn, Look.mix(Look.DIM, Look.TEXT, t));
    String shows = ui.trim(value, w - nw - 24);
    ui.text(shows, x + w - 14 - ui.width(shows), cy, Look.mix(Look.DIM, Look.ACCENT_SOFT, ui.lit(own, on)));
    y += 27;
    if (turn <= 0.001F) {
      hair();
      return false;
    }
    card = id;
    cardTop = y;
    cardTurn = turn;
    float high = heights.containsKey(id) ? heights.get(id) * turn : 0;
    if (id.equals(shown) && ui.since(shownAt, 0.4F) < 1) scroll.show(y - 27 - top + scroll.at, y + high - top + scroll.at + 8, height);
    ui.clip(x - 12, y, w + 24, high);
    cardFade = ui.fade;
    cardAlive = ui.live;
    ui.fade *= turn;
    ui.live &= open;
    return true;
  }

  void endCard() {
    float now = y + 5 - cardTop;
    Object own = own(Ui.key("card", card));
    // what a choice adds or removes glides as well
    float high = ui.ease(own, 5, now, Look.GLIDE);
    heights.put(card, high);
    ui.unclip();
    ui.fade = cardFade;
    ui.live = cardAlive;
    y = cardTop + high * cardTurn;
    hair();
  }

  /**
   * Add a line over the first {@link #card}.
   */
  void rule() {
    y += 4;
    hair();
  }

  private void hair() {
    ui.rect(x, y, w, ui.px, 0x14FFFFFF);
  }

  /**
   * Add a slider without a label.
   */
  void slide(Object id, float fraction, Ui.Slide slide) {
    ui.slider(own(id), x + 1, y + 5, w - 2, fraction, slide);
    y += 16;
  }

  void slider(Object id, String text, String value, float fraction, int[] colors, String tip, Ui.Slide slide) {
    label(id, text, value, tip);
    ui.slider(own(id), x + 1, y + 5, w - 2, fraction, colors, slide);
    y += 16;
  }

  void slider(Object id, String text, String value, float fraction, String tip, Ui.Slide slide) {
    label(id, text, value, tip);
    ui.slider(own(id), x + 1, y + 5, w - 2, fraction, slide);
    y += 16;
  }

  /**
   * Add a switch that has no effect right now.
   *
   * @param why What is shown instead of the switch.
   */
  void toggleOff(Object id, String text, String why) {
    float ww = ui.width(why, 9.5F);
    ui.text(ui.trim(text, w - ww - 8), x, y + 9.5F, 0xFF5D6472);
    ui.text(why, x + w - ww, y + 9.5F, 9.5F, 0xFF5D6472);
    y += 20;
  }

  void button(Object id, String text, String icon, boolean on, String tip, Runnable action) {
    ui.button(own(id), text, icon, x, y, w, 20, on ? Ui.PRIMARY : Ui.RAISED, true, action).tip(tip);
    y += 27;
  }

  void toggle(Object id, String text, boolean on, String tip, Runnable flip) {
    Object own = own(id), row = Ui.key(own, "row");
    float t = Math.max(ui.hot(row), ui.hot(own));
    Zone place = place(id, 19).click(() -> {
      dev.sui.sapphire.Gfx.click();
      flip.run();
    });
    if (tip != null) place.tip(tip);
    ui.text(ui.trim(text, w - 34), x, y + 9.5F, Look.mix(Look.MUTED, Look.TEXT, t));
    ui.toggle(own, x + w - 26, y + 3.5F, on, flip);
    y += 20;
  }

  /**
   * Add a line that opens and closes the rows after it.
   */
  void fold(Object id, String text, boolean open, Runnable flip) {
    float t = ui.hot(Ui.key(own(id), "row"));
    place(id, 21).click(() -> {
      dev.sui.sapphire.Gfx.click();
      flip.run();
    });
    ui.text("§l" + text, x, y + 10.5F, 10, Look.mix(Look.HEADING, Look.TEXT, t));
    ui.icon(open ? "chevron-down" : "chevron-right", x + w - 11, y + 5, 11, Look.mix(Look.MUTED, Look.TEXT, t));
    y += 22;
  }

  interface Open {
    void under(float left, float top, float bottom, float width);
  }

  void picker(Object id, String text, String value, String tip, Open open) {
    if (text != null) label(id, text, null, tip);
    float at = y;
    ui.picker(own(id), value, x, at, w, 21, () -> open.under(x, at, at + 21, w));
    y += 28;
  }

  /**
   * Add a line of text under its label.
   *
   * <p>The box keeps what is typed until it is done.
   */
  TextBox line(Object id, String text, String value, String placeholder, int max, String tip, TextBox.Changed done) {
    if (text != null) label(id, text, null, tip);
    TextBox box = box(id, max);
    if (ui.focus() != box && !box.text().equals(value)) box.text(value);
    box.placeholder(placeholder);
    box.commit = done;
    ui.field(box, x, y, w, 21, null);
    y += 28;
    return box;
  }

  private TextBox box(Object id, int max) {
    TextBox box = boxes.get(id);
    if (box == null) boxes.put(id, box = new TextBox(max));
    return box;
  }

  TextBox box(Object id) {
    return box(id, 200);
  }

  private double grabbed;
  private Object grabbing;

  /**
   * Add a label and a small field in part of a row.
   *
   * <p>Dragging the label sideways changes the number.
   */
  void number(Object id, String text, double value, int digits, double step, float left, float width, Number set) {
    number(id, text, value, digits, step, left, width, ui.width(text), set);
  }

  /**
   * Add a label and a small field in part of a row.
   *
   * @param words The longest label of the column, which lines up its fields.
   */
  void number(Object id, String text, double value, int digits, double step, float left, float width, float words, Number set) {
    TextBox box = box(id, 14);
    box.only = "0123456789.,-";
    String shown = Words.number(value, digits);
    if (ui.focus() != box && !box.text().equals(shown)) box.text(shown);
    box.commit = typed -> {
      try {
        set.to(Double.parseDouble(typed.trim().replace(',', '.')), true);
      } catch (NumberFormatException wrong) {
        box.text(shown);
      }
    };
    Object name = Ui.key(own(id), "name");
    float lw = Math.min(Math.max(width * 0.5F, width - 76), Math.max(13, words + 6)), t = Math.max(ui.hot(name), ui.holding(name) ? 1 : 0);
    ui.text(ui.trim(text, lw), left, y + 10, Look.mix(Look.MUTED, Look.ACCENT_SOFT, t));
    ui.zone(name, left - 2, y, lw, 20).tip("Drag sideways to change it").press(() -> grabbing = null).drag((dx, dy, done) -> {
      if (!name.equals(grabbing)) {
        grabbing = name;
        grabbed = value;
      }
      set.to(grabbed + Math.round((dx - ui.pressX()) / 2) * step * (ui.shift ? 10 : 1), done);
    });
    float fw = Math.min(76, width - lw);
    ui.field(box, left + width - fw, y, fw, 20, null);
  }

  void row(float h) {
    y += h;
  }

  /**
   * Returns the place of one of several buttons side by side.
   */
  float third(int index, int count) {
    return x + index * (w + 5) / count;
  }

  float cell(int count) {
    return (w + 5) / count - 5;
  }
}
