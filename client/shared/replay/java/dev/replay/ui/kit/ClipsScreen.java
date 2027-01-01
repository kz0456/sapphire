package dev.replay.ui.kit;

import dev.sui.gui.Emblem;
import dev.sui.gui.PacedScreen;
import dev.sui.gui.ScreenFade;
import dev.sui.input.Letters;
import dev.sui.sapphire.Gfx;
import dev.replay.engine.EngineImpl;
import java.util.BitSet;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * The base of the library, the editor and the player.
 *
 * <p>Turns input into events and handles popups, dialogs, short messages and frame pacing.
 */
public abstract class ClipsScreen extends GuiScreen implements PacedScreen {
  /**
   * The frames per second while nothing moves.
   */
  private static final int IDLE = 60;

  protected final Ui ui = new Ui();
  private Popup popup, leavingPopup;
  private Dialog dialog, leavingDialog;
  private final BitSet down = new BitSet(256);
  private String toast = "", toastIcon, toastButton;
  private int toastColor;
  private Runnable toastAction;
  private long toastAt, toastOut;
  private boolean broken, front;

  /**
   * Draw the page itself.
   */
  protected abstract void paint();

  /**
   * Invoked for a key that nothing above the page used.
   */
  protected abstract void key(char typed, int key, boolean repeat);

  /**
   * Whether the picture changes by itself, which needs the full frame rate.
   */
  protected boolean animating() {
    return false;
  }

  /**
   * The panel of the menu this screen follows, or null.
   */
  protected float[] cameFrom;

  /**
   * Returns where the panel of this screen is, for the screen that follows.
   *
   * <p>Null if it has none or has faded out.
   */
  protected float[] panel() {
    return null;
  }

  @Override
  public void initGui() {
    float[] before = ScreenFade.enter(this);
    if (before != null) cameFrom = before;
    Keyboard.enableRepeatEvents(true);
  }

  @Override
  public void onGuiClosed() {
    ScreenFade.left(panel());
    cameFrom = null;
    Keyboard.enableRepeatEvents(false);
    if (Mouse.isGrabbed()) Mouse.setGrabbed(false);
  }

  @Override
  public boolean doesGuiPauseGame() {
    return true;
  }

  @Override
  public final void drawScreen(int mouseX, int mouseY, float partialTicks) {
    if (broken) return;
    try {
      frame(partialTicks);
    } catch (RuntimeException | LinkageError error) {
      fail(error);
    }
  }

  /**
   * Invoked when something in here fails.
   *
   * <p>This closes the screen and never the game.
   */
  private void fail(Throwable error) {
    broken = true;
    EngineImpl.LOG.error("A Clips screen failed", error);
    mc.displayGuiScreen(null);
  }

  /**
   * Draw what is behind the page.
   */
  protected abstract void backdrop(float partialTicks);

  private void frame(float partialTicks) {
    boolean active = Display.isActive();
    if (front && !active) lostFocus();
    front = active;
    backdrop(partialTicks);
    ui.begin();
    try {
      paint();
      ui.fade = 1;
      ui.live = true;
      // a message never covers a menu
      boolean over = !(popup instanceof Menu);
      if (!over) toasts();
      popups();
      dialogs();
      if (over) toasts();
      ui.tooltip();
    } finally {
      ui.end();
    }
    if (mc.currentScreen == this) ScreenFade.draw(this);
    // this screen made way for the next one while it was drawing itself, and has nothing to show anymore
    else ScreenFade.stay();
  }

  /**
   * Invoked when the window went to the background, which releases all keys.
   */
  protected void lostFocus() {
    down.clear();
    modifiers();
    ui.drop();
  }

  /**
   * Draw the last screen now, behind the panel that follows.
   *
   * @return Whether what shows could be kept, which allows to cut the panel to a shape.
   */
  protected final boolean behind() {
    return ScreenFade.behindPanel(this);
  }

  private void popups() {
    if (leavingPopup != null) {
      float t = ui.since(leavingPopup.closedAt, Look.CLOSE);
      ui.live = false;
      if (t < 1) drawPopup(leavingPopup, 1 - t);
      else leavingPopup = null;
      ui.live = true;
    }
    if (popup == null) return;
    if (popup.openedAt == 0) popup.openedAt = ui.began;
    ui.zone("beside popup", 0, 0, ui.w, ui.h).click(this::closePopup).right(this::closePopup).wheel(n -> closePopup());
    drawPopup(popup, Look.settle(ui.since(popup.openedAt, Look.POP)));
  }

  private void drawPopup(Popup p, float shown) {
    float w = p.width(ui), h = p.height(ui), x = p.rightAligned ? p.x - w : p.x;
    boolean up = p.y + h > ui.h - 5 && p.above - h > 5;
    float y = up ? p.above - h : p.y;
    x = ui.snap(Math.max(5, Math.min(ui.w - w - 5, x)));
    y = ui.snap(Math.max(5, Math.min(ui.h - h - 5, y)) + (1 - shown) * (up ? 4 : -4));
    ui.fade = shown;
    ui.fill(x - 1, y + 1, w + 2, h + 3, 9, 0x40000000);
    ui.fill(x, y, w, h, 8, Look.POPUP);
    ui.outline(x, y, w, h, 8, 0x1CFFFFFF);
    p.draw(ui, x, y);
    ui.fade = 1;
  }

  private void dialogs() {
    if (leavingDialog != null) {
      float t = ui.since(leavingDialog.closedAt, Look.CLOSE);
      ui.live = false;
      ui.fade = 1 - t;
      if (t < 1) leavingDialog.draw(ui, 1);
      else leavingDialog = null;
      ui.fade = 1;
      ui.live = true;
    }
    if (dialog == null) return;
    if (dialog.openedAt == 0) dialog.openedAt = ui.began;
    ui.fade = Look.settle(ui.since(dialog.openedAt, Look.POP));
    dialog.draw(ui, ui.fade);
    ui.fade = 1;
  }

  protected float toastBottom() {
    return ui.h - 14;
  }

  private void toasts() {
    if (toastAt == 0) return;
    if (toastAt == 1) toastAt = ui.began;
    float age = (ui.now - toastAt) / 1.0e9F, stay = toastAction == null ? 3.2F : 6;
    boolean over = ui.over("toast") || ui.over("toast button");
    if (toastOut == 0 && age > stay && !over) toastOut = ui.began;
    float in = Look.settle(ui.since(toastAt, 0.19F)), out = toastOut == 0 ? 0 : ui.since(toastOut, 0.18F);
    if (out >= 1) {
      toastAt = 0;
      return;
    }
    if (toastOut == 0) ui.moving(0.1F);
    float button = toastButton == null ? 0 : ui.width("§l" + toastButton) + 16, icon = toastIcon == null ? 0 : 16;
    String text = ui.trim(toast, ui.w - 60 - button - icon);
    float w = ui.width(text) + 24 + icon + button, h = 24, x = ui.snap((ui.w - w) / 2);
    float y = ui.snap(toastBottom() - h + (1 - in) * 8 + out * 5);
    ui.fade = in * (1 - out);
    ui.fill(x, y, w, h, 8, 0xF21B2029);
    ui.outline(x, y, w, h, 8, 0x26FFFFFF);
    if (toastIcon != null) ui.icon(toastIcon, x + 10, y + 6.5F, 11, toastColor);
    ui.text(text, x + 12 + icon, y + h / 2, Look.TEXT);
    ui.zone("toast", x, y, w, h).click(() -> toastOut = toastOut == 0 ? ui.began : toastOut);
    if (toastButton != null) {
      float t = ui.hot("toast button");
      ui.text("§l" + toastButton, x + w - button + 4, y + h / 2, 10, Look.mix(Look.ACCENT_SOFT, -1, t));
      ui.zone("toast button", x + w - button, y, button, h).click(() -> {
        Gfx.click();
        toastOut = ui.began;
        if (toastAction != null) toastAction.run();
      });
    }
    ui.fade = 1;
  }

  public void say(String text) {
    say(text, "check", Look.GOOD, null, null);
  }

  public void warn(String text) {
    say(text, "triangle-alert", Look.WARN, null, null);
  }

  public void say(String text, String icon, int color, String button, Runnable action) {
    toast = text;
    toastIcon = icon;
    toastColor = color;
    toastButton = button;
    toastAction = action;
    toastAt = 1;
    toastOut = 0;
    ui.moving(0.3F);
  }

  public void open(Popup next) {
    closePopup();
    popup = next;
    ui.moving(0.3F);
  }

  public void closePopup() {
    if (popup == null) return;
    popup.closedAt = ui.now;
    leavingPopup = popup;
    popup = null;
  }

  public boolean popupOpen() {
    return popup != null;
  }

  public void ask(Dialog next) {
    closePopup();
    closeDialog();
    dialog = next;
    ui.focus(next.box);
    if (next.box != null) next.box.selectAll();
    ui.moving(0.3F);
  }

  public void closeDialog() {
    if (dialog == null) return;
    dialog.closedAt = ui.now;
    leavingDialog = dialog;
    if (dialog.box != null) ui.focus(null);
    dialog = null;
  }

  public Dialog dialog() {
    return dialog;
  }

  public Ui ui() {
    return ui;
  }

  @Override
  public void handleMouseInput() {
    if (broken || ui.k == 0) return;
    try {
      mouse();
    } catch (RuntimeException | LinkageError error) {
      fail(error);
    }
  }

  private void mouse() {
    float unit = mc.displayWidth / ui.w;
    if (!Mouse.isGrabbed()) ui.point(Mouse.getEventX() / unit, (mc.displayHeight - 1 - Mouse.getEventY()) / unit);
    int button = Mouse.getEventButton();
    if (button >= 0) {
      if (Mouse.getEventButtonState()) {
        if (!mousePressed(button)) ui.press(button);
      } else {
        mouseLetGo(button);
        ui.release(button);
      }
    }
    int wheel = Mouse.getEventDWheel();
    if (wheel != 0) {
      float notches = Math.abs(wheel) >= 120 ? wheel / 120F : Math.signum(wheel);
      if (!wheelTurned(notches)) ui.wheel(notches);
    }
  }

  /**
   * Handle a click before the zones on the canvas do.
   *
   * @return Whether it was used.
   */
  protected boolean mousePressed(int button) {
    return false;
  }

  protected void mouseLetGo(int button) {}

  protected boolean wheelTurned(float notches) {
    return false;
  }

  @Override
  public void handleKeyboardInput() {
    if (broken) return;
    try {
      keyboard();
    } catch (RuntimeException | LinkageError error) {
      fail(error);
    }
  }

  private void keyboard() {
    int key = Keyboard.getEventKey();
    char typed = Keyboard.getEventCharacter();
    boolean pressed = Keyboard.getEventKeyState();
    if (key > 0) {
      boolean repeat = pressed && down.get(key);
      down.set(key, pressed);
      modifiers();
      if (pressed) typed(typed, key, repeat);
      else keyLetGo(key);
    } else if (typed != 0 && pressed) typed(typed, key, false);
    Native.gameKeys(mc);
  }

  private void modifiers() {
    ui.ctrl = down.get(Keyboard.KEY_LCONTROL) || down.get(Keyboard.KEY_RCONTROL);
    ui.shift = down.get(Keyboard.KEY_LSHIFT) || down.get(Keyboard.KEY_RSHIFT);
    ui.alt = down.get(Keyboard.KEY_LMENU) || down.get(Keyboard.KEY_RMENU);
  }

  public boolean isDown(int key) {
    return down.get(key);
  }

  protected void keyLetGo(int key) {}

  /**
   * Whether a key counts by its place on the keyboard rather than its letter, like the ones used to walk.
   */
  protected boolean placed(int key) {
    return false;
  }

  private void typed(char typed, int pressed, boolean repeat) {
    int key = placed(pressed) ? pressed : Letters.of(pressed);
    ui.moving(0.4F);
    TextBox box = ui.focus();
    if (box != null) {
      if (dialog == null && popup != null && popup.before(ui, key)) return;
      boolean inDialog = dialog != null && dialog.box == box;
      // AltGr types characters and counts as Ctrl + Alt
      if (box.key(typed, key, ui.ctrl && !ui.alt, ui.shift)) {
        if (inDialog) dialog.key(key);
        else if (ui.focus() == box) ui.focus(null);
      }
      return;
    }
    if (dialog != null) {
      if (!repeat) dialog.key(key);
      return;
    }
    if (popup != null) {
      if (key == Keyboard.KEY_ESCAPE) closePopup();
      else popup.key(ui, typed, key);
      return;
    }
    key(typed, key, repeat);
  }

  @Override
  public int framesPerSecond() {
    return ui.k == 0 || animating() || ui.busy() || ScreenFade.running() || Emblem.moving() ? 0 : IDLE;
  }

  @Override
  public boolean working() {
    return false;
  }
}
