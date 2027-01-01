package dev.sui.gui;

import dev.sui.Sui;
import dev.sui.sapphire.Gfx;
import dev.sui.sapphire.Motion;
import dev.sui.sapphire.Soft;
import dev.sui.sapphire.Theme;
import dev.sui.sapphire.Type;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Moves and resizes the player's own background, right where it is shown.
 */
public final class BackgroundScreen extends GuiScreen {
  private static final int CHANGE = 0, CENTER = 1, RESET = 2, DONE = 3;
  private static final String[] LABELS = {"Change", "Center", "Reset", "Done"};
  private static final float HEIGHT = 54, PAD = 10, GAP = 4, BUTTON = 20, TEXT = 9, SMALL = 8;

  /**
   * What the mouse is dragging.
   */
  private static final int NOTHING = 0, PICTURE = 1, SLIDER = 2;

  private final GuiScreen parent;
  private final Motion[] hover = {Motion.light(), Motion.light(), Motion.light(), Motion.light()};
  private final Motion knob = Motion.light();
  private int dragging, pressed = -1;
  private float lastX, lastY, left, top, wide, button;

  private BackgroundScreen(GuiScreen parent) {
    this.parent = parent;
  }

  /**
   * Opens this for the player's own background, or lets them pick one if another one is shown.
   */
  public static void open() {
    if (media() == null) {
      CustomBackground.pick();
      return;
    }
    Minecraft mc = Minecraft.getMinecraft();
    Emblem.still();
    mc.displayGuiScreen(new BackgroundScreen(mc.currentScreen));
  }

  /**
   * Whether the player's own background is shown.
   */
  public static boolean adjustable() { return media() != null; }

  private static MenuMedia media() {
    Object scene = MenuBackground.scene();
    return scene instanceof MenuMedia ? (MenuMedia) scene : null;
  }

  @Override public void initGui() {
    dragging = NOTHING;
    pressed = -1;
    button = 48;
    for (String label : LABELS) button = Math.max(button, (float) Math.ceil(Type.width(label, TEXT)) + 14);
    button = Math.min(button, (width - 16 - 2 * PAD - 3 * GAP) / 4);
    wide = 4 * button + 3 * GAP + 2 * PAD;
    left = Math.round((width - wide) / 2);
    top = height - HEIGHT - 14;
    ScreenFade.enter(this);
  }

  @Override public void onGuiClosed() {
    super.onGuiClosed();
    CustomBackground.keepPlace();
    ScreenFade.left(null);
  }

  @Override public void updateScreen() { MenuPanorama.tick(); }

  private float buttonLeft(int i) { return left + PAD + i * (button + GAP); }
  private float buttonTop() { return top + HEIGHT - PAD - BUTTON; }

  private int buttonAt(float x, float y) {
    if (y < buttonTop() || y >= buttonTop() + BUTTON) return -1;
    for (int i = 0; i < LABELS.length; i++) if (x >= buttonLeft(i) && x < buttonLeft(i) + button) return i;
    return -1;
  }

  private boolean enabled(int i, MenuMedia media) { return i != CENTER || media != null && !media.place.centered(); }

  private float sliderLeft() { return left + PAD + Type.width("Size", TEXT) + 10; }
  private float sliderRight() { return left + wide - PAD - Type.width("500%", TEXT) - 8; }
  private float sliderY() { return top + 13; }

  private boolean overPanel(float x, float y) { return x >= left && x < left + wide && y >= top && y < top + HEIGHT; }

  private boolean overSlider(float x, float y) {
    return x >= sliderLeft() - 4 && x <= sliderRight() + 4 && Math.abs(y - sliderY()) <= 7;
  }

  private float smallest(MenuMedia media) { return BackgroundPlace.smallest(media.aspect(), width, height); }

  /**
   * Follows the mouse every frame, as the game only reports it every tick.
   */
  private void drag(MenuMedia media, float x, float y) {
    if (!Mouse.isButtonDown(0) || media == null) dragging = NOTHING;
    if (dragging == PICTURE && (x != lastX || y != lastY)) media.place.move(x - lastX, y - lastY, media.aspect(), width, height);
    if (dragging == SLIDER) {
      // each step of the slider changes the size by the same factor
      float part = Math.max(0, Math.min(1, (x - sliderLeft()) / (sliderRight() - sliderLeft()))), least = smallest(media);
      float size = least * (float) Math.pow(BackgroundPlace.LARGEST / least, part);
      // filling the screen exactly is easy to hit
      if (Math.abs(size - 1) < .025f) size = 1;
      media.place.resize(size, width / 2f, height / 2f, media.aspect(), width, height);
    }
    lastX = x;
    lastY = y;
  }

  @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
    MenuMedia media = media();
    float unit = Gfx.guiScale(), x = Mouse.getX() / unit, y = (mc.displayHeight - 1 - Mouse.getY()) / unit;
    drag(media, x, y);
    MenuPanorama.draw(width, height, partialTicks);
    // as dark as on the title screen
    Soft.rect(0, 0, width, height, 0x33000000);
    Soft.gradient(0, height - 40, width, 40, 0x00000000, 0x50000000);
    String status = CustomBackground.status(), note = status == null ? "Drag to move, scroll to resize" : status;
    Type.label(note, width / 2f + .5f, top - 8.5f, SMALL, 0xA0000000);
    Type.label(note, width / 2f, top - 9, SMALL, 0xFFFFFFFF);

    long now = System.nanoTime();
    float px = 1 / unit;
    Soft.shape(left, top + 2, wide, HEIGHT, 7, 0, 8, 0, .4f);
    Soft.rounded(left, top, wide, HEIGHT, 7, 0xF711151C, px);
    Soft.outline(left, top, wide, HEIGHT, 7, px, 0xFF343C4A);
    float size = media == null ? 1 : Math.max(smallest(media), media.place.size()), least = media == null ? 1 : smallest(media);
    float from = sliderLeft(), to = sliderRight(), middle = sliderY();
    float at = from + (to - from) * (least >= BackgroundPlace.LARGEST ? 0 : (float) (Math.log(size / least) / Math.log(BackgroundPlace.LARGEST / least)));
    Type.left("Size", left + PAD, middle, TEXT, 0xFF000000 | Theme.TEXT);
    String percent = Math.round(size * 100) + "%";
    Type.left(percent, left + wide - PAD - Type.width(percent, TEXT), middle, TEXT, 0xFF000000 | Theme.MUTED);
    Soft.rounded(from, middle - 1, to - from, 2, 1, 0xFF343C4A, px);
    Soft.rounded(from, middle - 1, Math.max(2, at - from), 2, 1, 0xFF000000 | Theme.ACCENT, px);
    float r = 3.5f + .7f * (float) knob.light(dragging == SLIDER || dragging == NOTHING && overSlider(x, y), now);
    Soft.rounded(at - r, middle - r, 2 * r, 2 * r, r, 0xFFFFFFFF, px);
    int over = dragging == NOTHING ? buttonAt(x, y) : -1;
    for (int i = 0; i < LABELS.length; i++) {
      boolean on = enabled(i, media);
      float hot = (float) hover[i].light(on && i == over, now), inset = pressed == i && i == over ? .5f : 0;
      Soft.button(buttonLeft(i) + inset, buttonTop() + inset, button - 2 * inset, BUTTON - 2 * inset, hot, i == DONE, false, on);
      Type.label(Type.cut(LABELS[i], TEXT, button - 6), buttonLeft(i) + button / 2, buttonTop() + BUTTON / 2, TEXT, 0xFF000000 | (on ? 0xFFFFFF : Theme.DIM));
    }
    if (pressed >= 0 && !Mouse.isButtonDown(0)) {
      int chosen = pressed;
      pressed = -1;
      if (chosen == over && enabled(chosen, media)) press(chosen, media);
    }
    ScreenFade.draw(this);
  }

  private void press(int id, MenuMedia media) {
    Gfx.click();
    if (id == CHANGE) CustomBackground.pick();
    else if (id == CENTER) media.place.center();
    else {
      if (id == RESET) MenuBackground.reset();
      close();
    }
  }

  private void close() {
    Emblem.still();
    mc.displayGuiScreen(parent);
  }

  @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
    if (button != 0) return;
    float unit = Gfx.guiScale();
    lastX = Mouse.getEventX() / unit;
    lastY = (mc.displayHeight - 1 - Mouse.getEventY()) / unit;
    if (overSlider(lastX, lastY)) dragging = SLIDER;
    else if (overPanel(lastX, lastY)) pressed = buttonAt(lastX, lastY);
    else dragging = PICTURE;
  }

  @Override public void handleMouseInput() {
    int wheel = Mouse.getEventDWheel();
    MenuMedia media = media();
    if (wheel != 0 && media != null) {
      float unit = Gfx.guiScale(), x = Mouse.getEventX() / unit, y = (mc.displayHeight - 1 - Mouse.getEventY()) / unit;
      boolean panel = overPanel(x, y);
      float from = Math.max(smallest(media), media.place.size()), to = from * (wheel > 0 ? 1.08f : 1 / 1.08f);
      if ((from - 1) * (to - 1) < 0) to = 1;
      media.place.resize(to, panel ? width / 2f : x, panel ? height / 2f : y, media.aspect(), width, height);
      return;
    }
    try {
      super.handleMouseInput();
    } catch (Exception error) {
      Sui.reportOnce("background screen input", error);
    }
  }

  @Override protected void keyTyped(char typed, int key) {
    if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) close();
  }
}
