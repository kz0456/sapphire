package dev.replay.engine.fake;

import dev.replay.api.ClipOffer;
import dev.replay.api.EngineSettings;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.Highlights;
import dev.replay.api.LibraryItem.Kind;
import dev.replay.api.OfferEnd;
import dev.replay.api.RecorderStatus;
import dev.replay.api.RecorderStatus.State;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayError;
import dev.replay.engine.EngineContext;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * Counts time instead of recording.
 *
 * <p>In a world it behaves as the real one does on a server.
 */
public final class FakeRecorder implements RecordingControl, Highlights {
  private static final int OFFER_TICKS = 200;

  private final EngineContext context;
  private final FakeLibrary library;
  private final double offerEvery = Double.parseDouble(Fake.option("offers", "0"));

  /**
   * The time a world was joined in seconds, or -1 if there is none.
   */
  private double joined = -1;
  private double lastLoop = Fake.seconds();

  /**
   * The time a recording was started in seconds, or -1 if there is none.
   */
  private double recorded = -1;
  private boolean paused;
  private boolean broken;
  private int saving;
  private List<Highlight> offered;
  private int offerId;
  private double offerEnds;
  private double nextOffer = Fake.seconds() + offerEvery;
  private boolean grew;
  private RecorderStatus told = RecorderStatus.off();

  public FakeRecorder(EngineContext context, FakeLibrary library) {
    this.context = context;
    this.library = library;
    Fake.each(context, this::loop);
  }

  private boolean loop() {
    double now = Fake.seconds();
    boolean inWorld = Minecraft.getMinecraft().theWorld != null;
    if (!inWorld || !context.settings().enabled) {
      joined = -1;
      closeOffer(OfferEnd.CANCELLED);
      if (recorded >= 0 && !(inWorld || context.settings().keepRecordingAcrossServers)) stop();
    } else if (joined < 0) {
      joined = now;
      nextOffer = now + offerEvery;
    }
    if (recorded >= 0 && !paused && joined >= 0) recorded += now - lastLoop;
    lastLoop = now;
    if (recorded > 8 && Fake.is("recorder", "error") && !broken) {
      broken = true;
      finish();
    }
    offers(now);
    RecorderStatus status = status();
    if (status.state != told.state || !java.util.Objects.equals(status.problem, told.problem)) {
      told = status;
      context.events().recorderChanged(status);
    }
    return true;
  }

  private void offers(double now) {
    if (offered != null && now > offerEnds) closeOffer(OfferEnd.TIMED_OUT);
    if (offered != null && !grew && now > offerEnds - OFFER_TICKS / 20.0 + 2) {
      grew = true;
      add(HighlightKind.KILL, 1);
      offerEnds = now + OFFER_TICKS / 20.0;
      context.events().offer(offer());
    }
    if (offerEvery <= 0 || joined < 0 || offered != null || now < nextOffer || context.settings().offers.isEmpty()) return;
    nextOffer = now + offerEvery;
    offered = new ArrayList<>();
    grew = false;
    offerId++;
    offerEnds = now + OFFER_TICKS / 20.0;
    add(HighlightKind.COMBO, 5);
    context.events().offer(offer());
  }

  private void add(HighlightKind kind, int count) {
    Highlight highlight = FakeLibrary.highlight(kind, (int) ((Fake.seconds() - joined) * 20), count);
    offered.add(highlight);
    context.events().highlight(highlight);
  }

  private void closeOffer(OfferEnd reason) {
    if (offered == null) return;
    ClipOffer offer = offer();
    offered = null;
    context.events().offerClosed(offer, reason);
  }

  @Override
  public ClipOffer offer() {
    if (offered == null) return null;
    int left = Math.max(0, (int) ((offerEnds - Fake.seconds()) * 20));
    return new ClipOffer(offerId, offered, context.settings().clipTicks, left, OFFER_TICKS);
  }

  @Override
  public void accept() {
    if (offered == null) return;
    Map<HighlightKind, Integer> marks = new EnumMap<>(HighlightKind.class);
    for (Highlight h : offered) marks.merge(h.kind, 1, Integer::sum);
    save(context.settings().clipTicks, marks);
    closeOffer(OfferEnd.ACCEPTED);
  }

  @Override
  public void decline() {
    closeOffer(OfferEnd.DECLINED);
  }

  private int buffered() {
    EngineSettings s = context.settings();
    return joined < 0 || !s.instantReplay ? 0 : (int) Math.min(s.bufferTicks, (Fake.seconds() - joined) * 20);
  }

  @Override
  public RecorderStatus status() {
    EngineSettings s = context.settings();
    State state = !s.enabled ? State.OFF : broken ? State.ERROR : recorded >= 0 ? paused ? State.PAUSED : State.RECORDING
        : !s.instantReplay ? State.OFF : joined < 0 ? State.WAITING : State.BUFFERING;
    ReplayError problem = broken ? ReplayError.of(ReplayError.Code.DISK_FULL)
        : Fake.is("recorder", "diskLow") ? new ReplayError(ReplayError.Code.DISK_LOW, "", 1_600_000_000L)
        : Fake.is("recorder", "microphone") && s.microphone ? ReplayError.of(ReplayError.Code.MICROPHONE_FAILED) : null;
    int buffered = buffered();
    return new RecorderStatus(state, (int) (Math.max(0, recorded) * 20), buffered, buffered * 4000L,
        (long) (Math.max(0, recorded) * 25_000), broken ? 200_000_000L : 91_000_000_000L, saving, problem);
  }

  @Override
  public ReplayError start() {
    if (joined < 0) return ReplayError.of(ReplayError.Code.NOT_IN_WORLD);
    if (recorded >= 0) return ReplayError.of(ReplayError.Code.ALREADY_RECORDING);
    broken = false;
    paused = false;
    recorded = 0;
    return null;
  }

  @Override
  public ReplayError stop() {
    if (recorded < 0) return ReplayError.of(ReplayError.Code.NOTHING_BUFFERED);
    finish();
    return null;
  }

  private void finish() {
    int ticks = (int) (recorded * 20);
    recorded = -1;
    paused = false;
    Fake.timed(context, 0.5, () -> library.saved(Kind.RECORDING, ticks, null))
        .onEnd(job -> context.events().recordingFinished(job.result()));
  }

  @Override
  public void pause() {
    paused = recorded >= 0;
  }

  @Override
  public void resume() {
    paused = false;
  }

  @Override
  public void cancel() {
    recorded = -1;
    paused = false;
  }

  @Override
  public ReplayError clip() {
    return clip(context.settings().clipTicks);
  }

  @Override
  public ReplayError clip(int lengthTicks) {
    if (joined < 0) return ReplayError.of(ReplayError.Code.NOT_IN_WORLD);
    if (buffered() < 20) return ReplayError.of(ReplayError.Code.NOTHING_BUFFERED);
    save(Math.min(lengthTicks, buffered()), null);
    return null;
  }

  private void save(int ticks, Map<HighlightKind, Integer> marks) {
    saving++;
    Fake.timed(context, 1.2, () -> null).onEnd(job -> {
      saving--;
      if (Fake.is("clip", "fail")) context.events().clipFailed(ReplayError.of(ReplayError.Code.DISK_FULL));
      else context.events().clipSaved(library.saved(Kind.CLIP, ticks, marks));
    });
  }

  @Override
  public ReplayError mark(String label) {
    if (joined < 0) return ReplayError.of(ReplayError.Code.NOT_IN_WORLD);
    context.events().highlight(new Highlight(HighlightKind.MARKER, (int) ((Fake.seconds() - joined) * 20), 0xFFFFFFFF, label, 1));
    return null;
  }
}
