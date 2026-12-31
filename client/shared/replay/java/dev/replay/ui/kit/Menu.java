package dev.replay.ui.kit;

import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.lwjgl.input.Keyboard;

/**
 * A list of actions or choices.
 */
public final class Menu extends Popup {
  private static final float ROW = 18, LINE = 7;

  private static final class Item {
    String label, icon, keys;
    boolean danger, stays;
    BooleanSupplier enabled = () -> true, chosen = () -> false;
    Runnable action;
  }

  private final List<Item> items = new ArrayList<>();
  private final Scroll scroll = new Scroll();
  private final ClipsScreen screen;
  private float least, wide;
  private int marked = -1;

  public Menu(ClipsScreen screen) {
    this.screen = screen;
  }

  public Menu least(float width) {
    least = width;
    return this;
  }

  public Menu item(String label, String icon, String keys, boolean enabled, Runnable action) {
    Item item = new Item();
    item.label = label;
    item.icon = icon;
    item.keys = keys == null ? "" : keys;
    item.enabled = () -> enabled;
    item.action = action;
    items.add(item);
    return this;
  }

  public Menu danger(String label, String icon, String keys, Runnable action) {
    item(label, icon, keys, true, action);
    items.get(items.size() - 1).danger = true;
    return this;
  }

  public Menu pick(String label, boolean chosen, Runnable action) {
    item(label, null, null, true, action);
    items.get(items.size() - 1).chosen = () -> chosen;
    return this;
  }

  /**
   * Add a switch, which keeps the menu open.
   */
  public Menu tick(String label, BooleanSupplier on, BooleanSupplier enabled, Runnable flip) {
    item(label, null, null, true, flip);
    Item item = items.get(items.size() - 1);
    item.chosen = on;
    item.enabled = enabled;
    item.stays = true;
    return this;
  }

  public Menu line() {
    if (!items.isEmpty() && items.get(items.size() - 1) != null) items.add(null);
    return this;
  }

  public boolean isEmpty() {
    return items.isEmpty();
  }

  @Override
  protected float width(Ui ui) {
    if (wide > 0) return wide;
    wide = least;
    for (Item item : items)
      if (item != null)
        wide = Math.max(wide, ui.width(item.label) + (item.icon != null ? 40 : item.stays || item.chosen.getAsBoolean() ? 37 : 30) + (item.keys.isEmpty() ? 0 : ui.width(item.keys, 9) + 14));
    return wide = Math.min(260, wide);
  }

  private float content() {
    float sum = 0;
    for (Item item : items) sum += item == null ? LINE : ROW;
    return sum;
  }

  @Override
  protected float height(Ui ui) {
    return Math.min(content() + 8, Math.min(230, ui.h - 24));
  }

  @Override
  protected void draw(Ui ui, float x, float y) {
    float mw = width(ui), mh = height(ui), top = y + 4 - scroll.at;
    scroll.step(ui, content(), mh - 8);
    ui.zone(this, x, y, mw, mh).wheel(n -> scroll.by(-n * 36));
    if (scroll.max > 0) ui.clip(x, y + 4, mw, mh - 8);
    for (int i = 0; i < items.size(); i++) {
      Item item = items.get(i);
      if (item == null) {
        ui.rect(x + 8, top + LINE / 2, mw - 16, ui.px, 0x1CFFFFFF);
        top += LINE;
        continue;
      }
      if (top > y - ROW && top < y + mh) {
        final int index = i;
        boolean enabled = item.enabled.getAsBoolean(), chosen = item.chosen.getAsBoolean();
        float t = enabled ? Math.max(ui.hot(item), ui.lit(item, marked == index)) : 0;
        ui.fill(x + 4, top, mw - 8, ROW, 5, Look.mix(Look.CLEAR, item.danger ? 0x22F2848F : 0x12FFFFFF, t));
        int color = !enabled ? 0xFF565C69 : item.danger ? Look.DANGER : chosen ? 0xFFA9CEFF : Look.mix(Look.SOFT, -1, t);
        if (item.icon != null) ui.icon(item.icon, x + 10, top + 3.5F, 11, enabled && !item.danger ? Look.mix(Look.MUTED, -1, t) : color);
        float left = x + (item.icon == null ? 12 : 27), tail = item.keys.isEmpty() ? 0 : ui.width(item.keys, 9) + 6;
        ui.text(ui.trim(item.label, x + mw - 12 - left - tail - (chosen ? 12 : 0)), left, top + ROW / 2, color);
        if (tail > 0) ui.right(item.keys, x + mw - 12, top + ROW / 2, 9, enabled ? Look.DIM : 0xFF474C57);
        if (chosen) ui.icon("check", x + mw - 20, top + 4, 10, color);
        ui.zone(item, x + 4, top, mw - 8, ROW).enabled(enabled).click(() -> run(item)).wheel(n -> scroll.by(-n * 36));
        if (ui.over(item)) marked = -1;
      }
      top += ROW;
    }
    if (scroll.max > 0) {
      ui.unclip();
      ui.edges(scroll, x + 1, y + 4, mw - 2, mh - 8, Look.POPUP);
      ui.scrollbar(scroll, x + mw - 5, y + 5, mh - 10, content());
    }
  }

  private void run(Item item) {
    Gfx.click();
    if (!item.stays) screen.closePopup();
    item.action.run();
  }

  @Override
  protected boolean key(Ui ui, char typed, int key) {
    if (key == Keyboard.KEY_DOWN || key == Keyboard.KEY_UP) {
      int step = key == Keyboard.KEY_DOWN ? 1 : -1, at = marked;
      for (int i = 0; i < items.size(); i++) {
        at = Math.floorMod(at < 0 && step < 0 ? items.size() - 1 : at + step, items.size());
        if (items.get(at) != null && items.get(at).enabled.getAsBoolean()) break;
      }
      marked = at;
      float top = 0;
      for (int i = 0; i < at; i++) top += items.get(i) == null ? LINE : ROW;
      scroll.show(top, top + ROW, height(ui) - 8);
      return true;
    }
    if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && marked >= 0) {
      run(items.get(marked));
      return true;
    }
    return false;
  }
}
