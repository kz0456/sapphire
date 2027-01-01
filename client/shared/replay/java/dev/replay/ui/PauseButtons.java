package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.EngineListener;
import dev.replay.api.LibraryItem;
import dev.replay.api.RecorderStatus.State;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.TextBox;
import dev.replay.ui.kit.Ui;
import dev.sui.feature.clips.ClipsModule;
import dev.sui.gui.Emblem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * The buttons of Clips on the pause menu.
 *
 * <p>A button to the library sits in a column beside the menu's own, with stop, pause and cancel above it while a match is
 * recorded. Under the menu is a line to name what was just recorded, or to confirm that it is deleted.
 */
final class PauseButtons implements ClipsModule.PauseMenu, EngineListener {
  private static final int OPEN = 9110, STOP = 9111, PAUSE = 9112, CANCEL = 9113;

  /**
   * A button of the game with an icon instead of text.
   */
  private static final class IconButton extends GuiButton {
    String icon;

    IconButton(int id, int x, int y, String icon) {
      super(id, x, y, 20, 20, "");
      this.icon = icon;
    }
  }

  private enum Strip { NONE, NAME, DELETE }

  private final UiPart part;
  private final GuiScreen screen;
  private final IconButton open, stop, pause, cancel;
  private final Ui ui = new Ui();
  private final TextBox name = new TextBox(64).placeholder("Name this recording");
  private Strip strip = Strip.NONE, last = Strip.NONE;
  private long stripAt;

  /**
   * The recording that was stopped here once its file is finished, and the name it will get.
   */
  private LibraryItem finished;
  private String wanted = "";
  private boolean waiting;

  PauseButtons(UiPart part, GuiScreen screen, List<GuiButton> buttons) {
    this.part = part;
    this.screen = screen;
    int x = screen.width / 2 + 104, y = screen.height / 4;
    open = new IconButton(OPEN, x, y + 80, "video");
    stop = new IconButton(STOP, x, y + 56, "stop");
    pause = new IconButton(PAUSE, x, y + 32, "pause");
    cancel = new IconButton(CANCEL, x, y + 8, "x");
    for (IconButton b : all()) buttons.add(b);
    Prefs.load();
    update();
    Replays.engine().addListener(this);
  }

  private IconButton[] all() {
    return new IconButton[] {open, stop, pause, cancel};
  }

  private static RecordingControl control() {
    return Replays.engine().recording();
  }

  private void update() {
    State state = control().status().state;
    boolean writing = state == State.RECORDING || state == State.PAUSED;
    stop.visible = pause.visible = cancel.visible = writing;
    pause.icon = state == State.PAUSED ? "play" : "pause";
  }

  @Override
  public int[] libraryButton() {
    return new int[] {open.xPosition, open.yPosition, 20, 20};
  }

  @Override
  public boolean pressed(GuiButton button) {
    switch (button.id) {
      case OPEN:
        int dots = dev.sui.sapphire.Gfx.guiScale();
        Emblem.from(Emblem.Kind.CAMERA, (open.xPosition + 10) * dots, (open.yPosition + 10) * dots, 12 * dots);
        part.openLibrary(screen);
        return true;
      case STOP:
        ReplayError error = control().stop();
        if (error == null) {
          waiting = true;
          finished = null;
          wanted = "";
          name.text("");
          show(Strip.NAME);
          ui.focus(name);
        }
        update();
        return true;
      case PAUSE:
        if (control().status().state == State.PAUSED) control().resume();
        else control().pause();
        update();
        return true;
      case CANCEL:
        show(Strip.DELETE);
        return true;
      default:
        return false;
    }
  }

  private void show(Strip next) {
    if (next == Strip.NONE && strip != Strip.NONE) last = strip;
    if (next != strip) stripAt = System.nanoTime();
    strip = next;
    if (next != Strip.NAME) ui.focus(null);
  }

  private void rename() {
    wanted = name.text().trim();
    show(Strip.NONE);
    apply();
  }

  private void apply() {
    if (finished == null || wanted.isEmpty()) return;
    Replays.engine().library().rename(finished.id, wanted);
    wanted = "";
  }

  @Override
  public void recordingFinished(LibraryItem recording) {
    if (!waiting) return;
    waiting = false;
    finished = recording;
    apply();
    if (left) Replays.engine().removeListener(this);
  }

  private boolean left;

  @Override
  public void closed() {
    if (strip == Strip.NAME) rename();
    left = true;
    // the file may still be on its way, so the name typed here waits for it
    if (!waiting || wanted.isEmpty()) Replays.engine().removeListener(this);
  }

  @Override
  public boolean clicked(int mouseX, int mouseY, int button) {
    if (strip == Strip.NONE || button != 0) return false;
    point(mouseX, mouseY);
    if (!ui.over("strip") && !onStrip()) {
      if (strip == Strip.NAME) rename();
      else show(Strip.NONE);
      return false;
    }
    ui.press(0);
    ui.release(0);
    return true;
  }

  private boolean onStrip() {
    return ui.pointer(box[0], box[1], box[2], box[3]);
  }

  @Override
  public boolean typed(char typed, int key) {
    if (strip == Strip.NONE) return false;
    boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    if (strip == Strip.DELETE) {
      if (key == Keyboard.KEY_ESCAPE) show(Strip.NONE);
      return true;
    }
    if (ui.focus() == null) ui.focus(name);
    if (!name.key(typed, key, GuiScreen.isCtrlKeyDown(), shift)) return true;
    if (key == Keyboard.KEY_ESCAPE) show(Strip.NONE);
    else rename();
    return true;
  }

  private void point(int mouseX, int mouseY) {
    if (ui.k > 0) ui.point((mouseX + 0.5F) / ui.k, (mouseY + 0.5F) / ui.k);
  }

  private final float[] box = new float[4];

  @Override
  public void draw(int mouseX, int mouseY) {
    update();
    ui.begin();
    point(mouseX, mouseY);
    float k = ui.k;
    State state = control().status().state;
    for (IconButton b : all()) {
      if (!b.visible) continue;
      float x = b.xPosition / k, y = b.yPosition / k, size = 20 / k, in = Math.round(12 / k);
      boolean over = mouseX >= b.xPosition && mouseY >= b.yPosition && mouseX < b.xPosition + 20 && mouseY < b.yPosition + 20;
      float t = ui.hot(b, over);
      ui.icon(b.icon, x + (size - in) / 2, y + (size - in) / 2, in, Look.mix(b == stop ? 0xFFFF8080 : 0xFFE0E0E0, 0xFFFFFFA0, t));
      String tip = b == open ? "Clips and recordings" : b == stop ? "Stop recording" : b == cancel ? "Stop and delete this recording"
          : state == State.PAUSED ? "Go on recording" : "Pause recording";
      String key = b == open || b == stop ? keyFor(b) : "";
      ui.zone(b, x, y, size, size).tip(tip, key);
    }
    if (Prefs.data.unseen) {
      float r = 2.4F;
      ui.fill((open.xPosition + 17.5F) / k - r - 1, (open.yPosition + 2.5F) / k - r - 1, 2 * r + 2, 2 * r + 2, r + 1, 0xFF0B0C10);
      ui.fill((open.xPosition + 17.5F) / k - r, (open.yPosition + 2.5F) / k - r, 2 * r, 2 * r, r, Look.ACCENT);
    }
    float shown = ui.ease("strip shown", 4, strip == Strip.NONE ? 0 : 1, 0.17F, 0);
    if (shown > 0.01F) strip(strip == Strip.NONE ? last : strip, shown);
    ui.tooltip();
    ui.end();
  }

  private static String keyFor(IconButton b) {
    ClipsModule module = dev.sui.feature.Features.get(ClipsModule.class);
    return module == null ? "" : UiPart.keyName(b.id == OPEN ? module.clipKey.code() : module.recordKey.code());
  }

  private void strip(Strip what, float shown) {
    float save = ui.buttonWidth("Save", null, 40), keep = ui.buttonWidth("Keep", null, 42), delete = ui.buttonWidth("Delete", null, 46);
    // the question and its two answers stay on one line
    float w = what == Strip.NAME ? 232 : ui.width("Delete this recording?") + keep + delete + 34, h = 34, x = ui.snap((ui.w - w) / 2), y = ui.snap(Math.min(ui.h - h - 6, (screen.height / 4 + 134) / ui.k) + (1 - shown) * -6);
    ui.fade = shown;
    ui.live = strip != Strip.NONE;
    box[0] = x;
    box[1] = y;
    box[2] = w;
    box[3] = h;
    ui.zone("strip", x, y, w, h);
    ui.fill(x, y, w, h, 8, 0xF514161B);
    ui.outline(x, y, w, h, 8, 0x24FFFFFF);
    if (what == Strip.NAME) {
      ui.field(name, x + 7, y + 7, w - save - 20, 20, null);
      ui.button("save name", "Save", null, x + w - save - 7, y + 7, save, 20, Ui.PRIMARY, true, this::rename);
    } else {
      ui.text("Delete this recording?", x + 12, y + h / 2, Look.TEXT);
      ui.button("keep", "Keep", null, x + w - delete - keep - 11, y + 7, keep, 20, Ui.RAISED, true, () -> show(Strip.NONE));
      ui.button("delete", "Delete", null, x + w - delete - 7, y + 7, delete, 20, Ui.DANGEROUS, true, () -> {
        control().cancel();
        show(Strip.NONE);
      });
    }
    ui.fade = 1;
    ui.live = true;
  }
}
