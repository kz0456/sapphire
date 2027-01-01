package dev.replay.ui;

import dev.sui.gui.Emblem;
import dev.sui.gui.ScreenFade;
import dev.sapphire.text.T;
import dev.replay.api.EngineListener;
import dev.replay.api.Highlight;
import dev.replay.api.ExportSettings;
import dev.replay.api.LibraryItem;
import dev.replay.api.PlayerSession;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.api.SourceDetails;
import dev.replay.api.ViewOptions;
import dev.replay.api.Job;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;
import dev.sui.gui.MenuPanorama;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Plays one clip or recording over the whole window.
 *
 * <p>The bar hides while the mouse does not move.
 */
final class WatchScreen extends ClipsScreen implements EngineListener {
  private static final float BAR = 54, HIDE = 1.8F;

  private final GuiScreen from;
  private final LibraryItem item;

  /**
   * Where the picture was in the library, as shares of the width and height of the canvas. The replay grows out of
   * there.
   */
  private final float[] origin;
  private Job<PlayerSession> opening;
  private PlayerSession session;
  private ReplayError error;
  private long openedAt, readyAt, closingAt, movedAt;
  private float lastX, lastY;
  private boolean dragging, wasPlaying, leaving, held, begun;
  private Runnable after;

  WatchScreen(GuiScreen from, LibraryItem item, float[] origin) {
    this.from = from;
    this.item = item;
    this.origin = origin;
  }

  @Override
  public void initGui() {
    super.initGui();
    if (begun) return;
    begun = true;
    Replays.engine().addListener(this);
    load();
  }

  private void load() {
    error = null;
    opening = Replays.engine().player().open(item);
    opening.onEnd(job -> {
      if (job.result() == null) {
        if (!leaving) error = job.error() == null ? ReplayError.of(ReplayError.Code.INTERNAL) : job.error();
        opening = null;
        return;
      }
      opening = null;
      if (leaving) {
        job.result().close(null);
        return;
      }
      session = job.result();
      session.titlePainter(Titles.PAINTER);
      session.view(ViewOptions.defaults());
      session.style(ExportSettings.defaults().withGrade(Prefs.live()));
      session.muted(Prefs.data.muted);
      session.play();
      readyAt = ui.now;
      movedAt = ui.now;
    });
  }

  @Override
  public void sessionClosed(ReplayError why) {
    session = null;
    if (!leaving && why != null) error = why;
  }

  private void leave(Runnable then) {
    if (leaving) return;
    leaving = true;
    closingAt = ui.now;
    after = then;
    held = ScreenFade.hold(this);
  }

  private void gone() {
    Replays.engine().removeListener(this);
    if (opening != null) opening.cancel();
    Runnable then = after;
    after = () -> { };
    if (session != null) session.close(then);
    else then.run();
  }

  private void back() {
    leave(() -> mc.displayGuiScreen(from));
  }

  @Override
  protected void backdrop(float partialTicks) {
    if (openedAt == 0 || ui.since(openedAt, Look.OPEN) < 1) MenuPanorama.draw(width, height, partialTicks);
  }

  @Override
  protected boolean animating() {
    return session != null && (session.playing() || !session.settled()) || opening != null;
  }

  @Override
  protected void paint() {
    if (openedAt == 0) openedAt = movedAt = ui.began;
    float open = Look.settle(ui.since(openedAt, 0.3F)), leave = closingAt == 0 ? 0 : ui.since(closingAt, Look.CLOSE);
    if (leaving && (held || leave >= 1) && closingAt != 0) {
      closingAt = 0;
      gone();
    }
    if (leaving && closingAt == 0) leave = 1;
    ui.rect(0, 0, ui.w, ui.h, Look.alpha(0xFF000000, ScreenFade.running() ? 1 : open));
    ui.live = !leaving;
    if (Math.abs(ui.mx - lastX) + Math.abs(ui.my - lastY) > 0.5F) movedAt = ui.now;
    lastX = ui.mx;
    lastY = ui.my;
    ui.zone("picture", 0, 0, ui.w, ui.h).click(this::toggle);

    SourceDetails details = Sources.details(item.id);
    float shape = details == null || details.recordedHeight <= 0 ? 16 / 9F : details.recordedWidth / (float) details.recordedHeight;
    float[] at = Picture.fit(ui, shape, 0, 0, ui.w, ui.h);
    float[] grown = at.clone();
    if (origin != null && !ui.sprung(openedAt)) {
      float[] start = {origin[0] * ui.w, origin[1] * ui.h, origin[2] * ui.w, origin[3] * ui.w};
      float grow = ui.spring(openedAt, 24, 12, Math.abs(at[2] - start[2]));
      for (int i = 0; i < 4; i++) grown[i] = start[i] + (at[i] - start[i]) * grow;
    }
    float ready = session == null ? 0 : ui.since(readyAt, Look.PAGE);
    ui.fade = 1 - leave;
    if (ready < 1) Sources.picture(ui, item.id, item.thumbnailTick, grown[0], grown[1], grown[2], grown[3], 7 * (1 - open), -1);
    if (session != null) {
      ui.fade = ready * (1 - leave);
      Picture.session(ui, session, at, 0);
    }
    ui.fade = 1 - leave;
    if (error != null) failed();
    else if (session == null || !session.settled()) waiting(session == null ? opening == null ? 0 : (float) opening.progress() : (float) session.seekProgress());
    boolean still = session != null && session.playing() && !dragging && !popupOpen() && (ui.now - movedAt) / 1.0e9F > HIDE;
    float bar = ui.ease("bar", 4, still ? 0 : 1, Look.GLIDE, 0) * open * (1 - leave);
    playHere = false;
    if (!leaving) {
      double unit = 1 / ui.px;
      Emblem.playing(session != null && session.playing());
      playHere = Emblem.at("player", Emblem.Kind.PLAY, ui.w / 2 * unit, (ui.h - BAR + 32) * unit, 22 * unit, false);
      Emblem.hidden(bar < 0.5F);
    }
    if (bar > 0.01F) bar(bar, details);
  }

  private void waiting(float progress) {
    float in = ui.ease("waiting", 4, 1, 0.3F, 0);
    if (session != null && (ui.now - seekAt) / 1.0e9F < 0.25F) return;
    ui.fade *= in;
    float w = Math.max(120, ui.width(session == null ? "Loading the replay" : "Finding this moment")), x = (ui.w - w) / 2, y = ui.h / 2;
    ui.fill(x - 14, y - 19, w + 28, 38, 9, 0xD808090C);
    ui.centered(session == null ? "Loading the replay" : "Finding this moment", ui.w / 2, y - 5, 10, Look.TEXT);
    ui.progress("waiting", x, y + 8, w, 3, progress <= 0 ? -1 : progress);
    ui.fade = 1;
  }

  private long seekAt;

  private void failed() {
    float y = ui.h / 2;
    ui.rect(0, 0, ui.w, ui.h, 0xA0000000);
    ui.icon("triangle-alert", ui.w / 2 - 10, y - 42, 20, Look.WARN);
    ui.centered("§lThis cannot be played", ui.w / 2, y - 10, 12, Look.TEXT);
    ui.centered(Words.error(error), ui.w / 2, y + 7, 10, Look.MUTED);
    ui.button("again", "Try again", "refresh-cw", (ui.w - ui.buttonWidth("Try again", "refresh-cw", 90)) / 2, y + 24, ui.buttonWidth("Try again", "refresh-cw", 90), 22, Ui.RAISED, true, this::load);
  }

  private void bar(float shown, SourceDetails details) {
    float slide = (1 - shown) * 10, keep = ui.fade;
    ui.fade = shown;
    ui.shade(0, 0, ui.w, 40, 0xF4000000, 0xC8000000);
    ui.shade(0, 40, ui.w, 34, 0xC8000000, 0x00000000);
    ui.shade(0, ui.h - 104, ui.w, 44, 0x00000000, 0xB8000000);
    ui.shade(0, ui.h - 60, ui.w, 60, 0xB8000000, 0xF0000000);
    float top = 22 - slide;
    ui.iconButton("back", "chevron-left", 10, top - 11, 22, false, true, Look.SOFT, this::back).tip("Back to the library", "Esc");
    float edit = ui.buttonWidth("Edit", "scissors");
    String title = ui.trim("§l" + Sources.shown(item), ui.w - 90 - edit, 12);
    ui.text(title, 40, top, 12, -1);
    if (session != null && !session.problems().isEmpty()) {
      float beside = 46 + ui.width(title, 12);
      ui.icon("triangle-alert", beside, top - 5, 10, Look.WARN);
      ui.zone("problems", beside - 4, top - 9, 18, 18).tip(Words.problems(session.problems()));
    }
    ui.button("edit", "Edit", "scissors", ui.w - 12 - edit, top - 11, edit, 22, Ui.PRIMARY, true,
        () -> leave(() -> mc.displayGuiScreen(EditorScreen.of(from, item, new float[] {0, 0, 1, ui.h / ui.w})))).tip("Open it in the editor", "E");
    if (session == null) {
      playButton(ui.h - BAR + slide + 32);
      ui.fade = keep;
      return;
    }
    float y = ui.h - BAR + slide, x = 16, w = ui.w - 32;
    int length = Math.max(1, session.duration());
    double time = session.time();
    float t = Math.max(ui.hot("line"), dragging ? 1 : 0), thick = 3 + 2 * t, cy = y + 8;
    ui.fill(x, cy - thick / 2, w, thick, thick / 2, 0x40FFFFFF);
    float to = (float) (w * Math.min(1, time / length));
    ui.fill(x, cy - thick / 2, Math.max(thick, to), thick, thick / 2, Look.ACCENT);
    ui.zone("line", x - 6, y - 4, w + 12, 24).click(() -> seek((ui.mx - x) / w * length, true)).drag((dx, dy, done) -> {
      if (!dragging) {
        dragging = true;
        wasPlaying = session != null && session.playing();
        if (session != null) session.pause();
      }
      seek(Math.max(0, Math.min(1, (dx - x) / w)) * length, done);
      if (done) {
        dragging = false;
        if (wasPlaying && session != null) session.play();
      }
    });
    if (details != null)
      for (int i = 0; i < details.highlights.size(); i++) {
        Highlight mark = details.highlights.get(i);
        double tick = session.project().timelineTick(0, mark.tick);
        float mx = x + (float) (w * tick / length);
        Object id = Ui.key("mark", i);
        ui.gem(mx, cy, 4 + ui.hot(id) * 1.2F, 0, Words.color(mark.kind));
        ui.zone(id, mx - 5, cy - 6, 10, 12).tip(Words.highlight(mark) + ", " + Words.time(tick)).click(() -> seek(tick - 40, true));
      }
    ui.gem(x + to, cy, 5.5F + t, 0, -1);
    float row = y + 32, middle = ui.w / 2;
    ui.digits(Words.time(time) + " / " + Words.time(length), x, row, 10, Look.SOFT);
    ui.iconButton("last mark", "chevron-first", middle - 53, row - 11, 22, false, true, Look.SOFT, () -> jump(-1)).tip("Previous highlight", "Up");
    ui.iconButton("step back", "skip-back", middle - 32, row - 11, 22, false, true, Look.SOFT, () -> step(-20)).tip("1 second back", "Shift+Left");
    playButton(row);
    ui.zone("play", middle - 11, row - 11, 22, 22).tip(session.playing() ? "Pause" : "Play", "Space").click(this::toggle);
    ui.iconButton("step on", "skip-forward", middle + 10, row - 11, 22, false, true, Look.SOFT, () -> step(20)).tip("1 second on", "Shift+Right");
    ui.iconButton("next mark", "chevron-last", middle + 31, row - 11, 22, false, true, Look.SOFT, () -> jump(1)).tip("Next highlight", "Down");
    float right = x + w;
    ui.iconButton("mute", session.muted() ? "volume-x" : "volume-2", right - 22, row - 11, 22, false, true, Look.SOFT, this::mute)
        .tip(session.muted() ? "Sound on" : "Mute", "M");
    String[] rates = {".25x", ".5x", "1x", "2x", "4x"};
    ui.segments("rate", rates, rateIndex(), right - 28 - 150, row - 9, 150, 18, i -> session.rate(RATES[i]));
    ui.fade = keep;
  }

  /**
   * Whether the logo has become the play button and lies still.
   */
  private boolean playHere;

  private void playButton(float row) {
    if (!playHere) return;
    float middle = ui.w / 2;
    Emblem.beneath();
    ui.fill(middle - 11, row - 11, 22, 22, 7, Look.mix(Look.ACCENT, Look.ACCENT_SOFT, ui.hot("play")));
    ui.icon(session != null && session.playing() ? "pause" : "play", middle - 6, row - 6, 12, Look.INK);
  }

  private static final double[] RATES = {0.25, 0.5, 1, 2, 4};

  private int rateIndex() {
    for (int i = 0; i < RATES.length; i++) if (session.rate() == RATES[i]) return i;
    return -1;
  }

  private void toggle() {
    if (session == null) return;
    if (session.playing()) session.pause();
    else session.play();
    movedAt = ui.now;
  }

  private void seek(double tick, boolean exact) {
    if (session == null) return;
    if (exact) {
      session.seek(tick);
      seekAt = ui.now;
    } else session.scrub(tick);
    movedAt = ui.now;
  }

  private void step(int ticks) {
    if (session != null) seek(Math.floor(session.time()) + ticks, true);
  }

  private void jump(int way) {
    SourceDetails details = Sources.details(item.id);
    if (session == null || details == null) return;
    double now = session.time(), best = -1;
    for (Highlight mark : details.highlights) {
      double tick = session.project().timelineTick(0, mark.tick) - 40;
      if (way > 0 ? tick > now + 1 && (best < 0 || tick < best) : tick < now - 20 && tick > best) best = tick;
    }
    seek(best >= 0 ? best : way > 0 ? session.duration() : 0, true);
  }

  private void mute() {
    if (session == null) return;
    session.muted(!session.muted());
    Prefs.data.muted = session.muted();
    Prefs.save();
  }

  @Override
  protected void key(char typed, int key, boolean repeat) {
    switch (key) {
      case Keyboard.KEY_ESCAPE: back(); break;
      case Keyboard.KEY_SPACE: case Keyboard.KEY_K: if (!repeat) toggle(); break;
      case Keyboard.KEY_LEFT: step(ui.shift ? -20 : -1); break;
      case Keyboard.KEY_RIGHT: step(ui.shift ? 20 : 1); break;
      case Keyboard.KEY_UP: jump(-1); break;
      case Keyboard.KEY_DOWN: jump(1); break;
      case Keyboard.KEY_HOME: seek(0, true); break;
      case Keyboard.KEY_END: if (session != null) seek(session.duration(), true); break;
      case Keyboard.KEY_M: mute(); break;
      case Keyboard.KEY_E: leave(() -> mc.displayGuiScreen(EditorScreen.of(from, item, new float[] {0, 0, 1, ui.h / ui.w}))); break;
      default:
    }
  }

  /**
   * Close the replay, even if Alt+F4 or the screen of another mod closed this one.
   */
  @Override
  public void onGuiClosed() {
    super.onGuiClosed();
    if (leaving) return;
    leaving = true;
    after = () -> { };
    gone();
  }
}
