package dev.replay.ui;

import dev.sapphire.text.T;
import dev.replay.api.ClipOffer;
import dev.replay.api.EngineListener;
import dev.replay.api.EngineSettings;
import dev.replay.api.HighlightKind;
import dev.replay.api.LibraryItem;
import dev.replay.api.OfferEnd;
import dev.replay.api.RecorderStatus;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayEngine;
import dev.replay.api.ReplayError;
import dev.replay.api.Replays;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;
import dev.replay.ui.kit.Look;
import dev.sui.Sui;
import dev.sui.feature.clips.ClipsModule;
import dev.sui.gui.UiClock;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

/**
 * Starts the screens, the keys and the HUD part of Clips.
 */
public final class UiPart implements Part, ClipsModule.Host, EngineListener {
  private static final long AGAIN = 6_000_000_000L;

  private final Pill pill = new Pill();
  private long offAt;
  private int offKey;

  @Override
  public void start(EngineContext context) {
    Desktop.use(context);
    Prefs.use(context);
    ClipsModule.host(this);
    context.post(() -> Replays.engine().addListener(this));
  }

  static String keyName(int code) {
    if (code == 0) return "";
    if (code < 0) return T.f("Mouse %d", code + 101);
    String name = code < 256 ? Keyboard.getKeyName(code) : String.valueOf((char) (code - 256)).toUpperCase(java.util.Locale.ROOT);
    if (name == null || name.length() < 2) return name == null ? "" : name;
    String own = T.in("key", name);
    if (!own.equals(name)) return own;
    return name.length() > 3 ? name.charAt(0) + name.substring(1).toLowerCase(java.util.Locale.ROOT) : name;
  }

  @Override
  public String folder() {
    return Words.folder(Folders.clips());
  }

  @Override
  public void chooseFolder() {
    Folders.chooseClips();
  }

  @Override
  public void tick(ClipsModule module) {
    apply(module);
    keys(module);
    if (module.enabled() || pill.shown()) pill.tick(module);
  }

  /**
   * Apply the settings of the module to the engine.
   */
  private static void apply(ClipsModule module) {
    ReplayEngine engine = Replays.engine();
    EngineSettings s = engine.settings();
    int length = Math.round(module.length.get()) * 20, tail = Math.round(module.tail.get()) * 20;
    boolean on = module.enabled(), offering = module.highlights.get();
    if (s.enabled == on && s.clipTicks == length && s.highlightTailTicks == tail && s.comboHits == Math.round(module.comboHits.get())
        && s.bufferMegabytes == Math.round(module.buffer.get()) && s.autoSaveHighlights == module.autoSave.get()
        && s.notifyClipSaved == module.notifySaved.get() && s.keepRecordingAcrossServers == module.acrossServers.get()
        && s.microphone == module.microphone.get() && s.freeCameraCollision == module.collision.get() && s.clipFolder.equals(module.folder.get().trim())
        && s.offers.contains(HighlightKind.COMBO) == (offering && module.combos.get())
        && s.offers.contains(HighlightKind.KILL) == (offering && module.kills.get())
        && s.offers.contains(HighlightKind.BED) == (offering && module.beds.get())) return;
    EnumSet<HighlightKind> offers = EnumSet.noneOf(HighlightKind.class);
    if (offering && module.combos.get()) offers.add(HighlightKind.COMBO);
    if (offering && module.kills.get()) {
      offers.add(HighlightKind.KILL);
      offers.add(HighlightKind.FINAL_KILL);
    }
    if (offering && module.beds.get()) offers.add(HighlightKind.BED);
    engine.settings(s.withEnabled(on).withClipTicks(length).withBufferTicks(Math.max(s.bufferTicks, 2 * length)).withHighlightTailTicks(tail)
        .withComboHits(Math.round(module.comboHits.get())).withBufferMegabytes(Math.round(module.buffer.get()))
        .withAutoSaveHighlights(module.autoSave.get()).withNotifyClipSaved(module.notifySaved.get())
        .withKeepRecordingAcrossServers(module.acrossServers.get()).withMicrophone(module.microphone.get())
        .withFreeCameraCollision(module.collision.get()).withClipFolder(module.folder.get().trim()).withOffers(offers));
  }

  private void keys(ClipsModule module) {
    // the game only counts presses while no screen is open, so nothing happens here during typing
    boolean clip = module.clipPressed(), record = module.recordPressed(), open = module.openPressed(), clip15 = module.clip15Pressed(),
        clip30 = module.clip30Pressed(), pause = module.pausePressed(), mark = module.markPressed(), instant = module.instantPressed(),
        skip = module.skipPressed();
    if (!(clip || record || open || clip15 || clip30 || pause || mark || instant || skip)) return;
    if (!module.enabled()) {
      if (clip || record) whileOff(module, clip);
      return;
    }
    RecordingControl control = Replays.engine().recording();
    RecorderStatus.State state = control.status().state;
    boolean writing = state == RecorderStatus.State.RECORDING || state == RecorderStatus.State.PAUSED;
    if (clip) {
      if (pill.offer() != null) {
        Replays.engine().highlights().accept();
        saving(null);
      } else saving(control.clip());
    }
    if (skip && !clip) Replays.engine().highlights().decline();
    if (clip15) saving(control.clip(300));
    if (clip30) saving(control.clip(600));
    if (record) {
      ReplayError error = writing ? control.stop() : control.start();
      if (error != null) pill.say(T.f("Not recording \u00B7 %s", Words.brief(error)), Look.WARN, 3);
      else if (writing) pill.working("Saving recording");
    }
    if (pause && writing) {
      if (state == RecorderStatus.State.PAUSED) control.resume();
      else control.pause();
    }
    if (mark) {
      ReplayError error = control.mark("");
      if (error == null) pill.say("Marker added", 0, 1.6F);
      else pill.say(T.f("No marker \u00B7 %s", Words.brief(error)), Look.WARN, 3);
    }
    if (instant) {
      EngineSettings s = Replays.engine().settings();
      Replays.engine().settings(s.withInstantReplay(!s.instantReplay));
      pill.say(s.instantReplay ? "Clips paused" : "Clips on again", 0, 2);
    }
    if (open) openLibrary(null);
  }

  /**
   * Invoked when a key is pressed while the module is off.
   *
   * <p>The first press says so and a second one soon after turns it on. It never claims to have saved the missed moment.
   */
  private void whileOff(ClipsModule module, boolean clip) {
    if (module.serverBlocked()) {
      pill.say("This server does not allow Clips", Look.WARN, 3);
      return;
    }
    long now = UiClock.nanos();
    int key = clip ? module.clipKey.code() : module.recordKey.code();
    if (offAt == 0 || now - offAt > AGAIN || offKey != key) {
      offAt = now;
      offKey = key;
      pill.say(T.f("Clips are off \u00B7 %s again to turn on", keyName(key)), 0, 6);
      return;
    }
    offAt = 0;
    module.enabled(true);
    if (Sui.config() != null) Sui.config().save(Sui.hud());
    apply(module);
    if (clip) pill.say(T.f("Clips on \u00B7 saves your last %ds from now", Math.round(module.length.get())), 0, 4);
    else {
      ReplayError error = Replays.engine().recording().start();
      pill.say(error == null ? "Clips on \u00B7 recording" : T.f("Clips on \u00B7 %s", Words.brief(error)), error == null ? 0 : Look.WARN, 3);
    }
  }

  private void saving(ReplayError error) {
    if (error != null) pill.say(T.f("Not saved \u00B7 %s", Words.brief(error)), Look.WARN, 3.5F);
    else if (Replays.engine().settings().notifyClipSaved) pill.working("Saving clip");
  }

  @Override
  public void clipSaved(LibraryItem clip) {
    Prefs.load();
    Prefs.data.unseen = true;
    Prefs.save();
    if (Replays.engine().settings().notifyClipSaved)
      pill.say(T.f("Clip saved \u00B7 %ds", Math.round((clip.endTick - clip.startTick) / 20F)), Look.GOOD, 2.6F);
    else pill.quiet();
  }

  @Override
  public void clipFailed(ReplayError error) {
    pill.say(T.f("Not saved \u00B7 %s", Words.brief(error)), Look.WARN, 4);
  }

  @Override
  public void recordingFinished(LibraryItem recording) {
    if (recording != null) pill.say(T.f("Recording saved \u00B7 %s", Words.length(recording.endTick - recording.startTick)), Look.GOOD, 2.6F);
  }

  @Override
  public void offerClosed(ClipOffer offer, OfferEnd reason) {}

  @Override
  public boolean boxShown(ClipsModule module) {
    return pill.shown();
  }

  @Override
  public float boxWidth(ClipsModule module, boolean editor) {
    return pill.width(module, editor);
  }

  @Override
  public float boxOpacity(boolean editor) {
    return pill.opacity(editor);
  }

  @Override
  public void drawBox(ClipsModule module, boolean editor) {
    pill.draw(module, editor);
  }

  @Override
  public void openLibrary(GuiScreen from) {
    ClipsModule.opened();
    Minecraft.getMinecraft().displayGuiScreen(new LibraryScreen(from));
  }

  @Override
  public ClipsModule.PauseMenu pauseMenu(GuiScreen screen, List<GuiButton> buttons) {
    return new PauseButtons(this, screen, buttons);
  }

  @Override
  public void findFfmpeg(java.util.function.Consumer<java.io.File> done) {
    dev.replay.api.FfmpegSetup ffmpeg = Replays.engine().ffmpeg();
    if (ffmpeg.state() == dev.replay.api.FfmpegSetup.State.FOUND) {
      done.accept(ffmpeg.path());
      return;
    }
    ffmpeg.search().onEnd(search -> done.accept(Boolean.TRUE.equals(search.result()) ? Replays.engine().ffmpeg().path() : null));
  }

  @Override
  public String ffmpegOffer() {
    dev.replay.api.FfmpegSetup.Offer offer = Replays.engine().ffmpeg().offer();
    return offer == null ? null : Words.bytes(offer.bytes) + ", " + offer.publisher + ", " + offer.licence;
  }

  @Override
  public java.util.function.DoubleSupplier downloadFfmpeg(java.util.function.Consumer<java.io.File> done) {
    dev.replay.api.FfmpegSetup.Offer offer = Replays.engine().ffmpeg().offer();
    if (offer == null) {
      done.accept(null);
      return () -> -1;
    }
    dev.replay.api.Job<java.io.File> download = Replays.engine().ffmpeg().download(offer);
    download.onEnd(job -> done.accept(job.state() == dev.replay.api.Job.State.DONE ? job.result() : null));
    return download::progress;
  }
}
